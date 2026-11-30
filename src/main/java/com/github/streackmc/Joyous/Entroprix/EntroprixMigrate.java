package com.github.streackmc.Joyous.Entroprix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.github.streackmc.Joyous.utils.jlogger;

/**
 * 配置版本迁移（v1 → v2）
 * <p>
 * v1 的奖励只有一个 {@code commands} 列表；v2 把它拆成 {@code cmd} 与 {@code item}，
 * 指令键也从 {@code commands} 改名为 {@code cmd}。为了让老配置真正落到新结构上
 * （而不只是「读的时候兼容一下」），启动时会做一次原地改写：
 * <ol>
 *   <li>把行首的 {@code commands:} 键改名为 {@code cmd:}；</li>
 *   <li>在文件末尾写入 {@code version: 2}；</li>
 *   <li>改写前先备份原文件。</li>
 * </ol>
 * <p>
 * <b>刻意不走 {@link com.github.streackmc.StreackLib.types.SConfig}</b>：那个库写盘会
 * 整文件重排、把注释全部丢弃，而这份配置里满是保底机制的说明。这里只做行级键名替换，
 * 缩进、空行、注释、引号风格全部原样保留，diff 里能一眼看清改了什么。
 * <p>
 * 整个过程是幂等的：{@code version} 已经是 2 时直接返回，不做任何 IO。
 * 任何一步失败都只记警告并放弃（读取侧仍兼容 {@code commands}，功能不受影响）。
 *
 * @author Neonai
 * @since 0.4.1
 */
final class EntroprixMigrate {

  /** 当前配置结构版本 */
  static final int CURRENT_VERSION = 2;

  /** 顶层 {@code version: N} 行 */
  private static final Pattern VERSION_LINE =
      Pattern.compile("(?m)^version[ \\t]*:[ \\t]*(\\d+)[ \\t]*$");

  /**
   * 行首的 {@code commands} 键
   * <p>
   * 只认「行首（允许缩进与 {@code - } 前缀）+ 键名 + 冒号」，因此
   * {@code # commands: ...} 这类注释、以及指令值里出现的同名字样都不会被误伤。
   */
  private static final Pattern LEGACY_CMD_KEY =
      Pattern.compile("(?m)^([ \\t]*(?:-[ \\t]+)?)commands([ \\t]*:.*)$");

  private EntroprixMigrate() {
  }

  /**
   * 执行迁移
   *
   * @param file 配置文件
   * @return 是否发生了改写
   */
  static boolean run(Path file) {
    if (file == null || !Files.isRegularFile(file)) {
      return false;
    }
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      jlogger.warn("Entroprix 无法读取配置以检查版本：%s", e.getLocalizedMessage());
      return false;
    }

    int version = readVersion(text);
    if (version >= CURRENT_VERSION) {
      return false;
    }

    String renamed = renameCommandKeys(text);
    int replaced = countMatches(text);
    String migrated = writeVersion(renamed, CURRENT_VERSION);

    Path backup = backupPath(file);
    try {
      if (!Files.exists(backup)) {
        Files.copy(file, backup, StandardCopyOption.COPY_ATTRIBUTES);
      }
      writeAtomically(file, migrated);
    } catch (IOException e) {
      jlogger.warn("Entroprix 配置迁移失败（已放弃，旧格式仍可正常读取）：%s", e.getLocalizedMessage());
      return false;
    }

    jlogger.info("Entroprix 配置已从 v%s 迁移到 v%s：%s 处 commands 改写为 cmd，原文件备份于 %s",
        version, CURRENT_VERSION, replaced, backup.getFileName());
    return true;
  }

  /** 读出配置版本；没有 {@code version} 行时按 v1 处理 */
  private static int readVersion(String text) {
    Matcher matcher = VERSION_LINE.matcher(text);
    if (!matcher.find()) {
      return 1;
    }
    try {
      return Integer.parseInt(matcher.group(1));
    } catch (NumberFormatException ignored) {
      return 1;
    }
  }

  private static int countMatches(String text) {
    Matcher matcher = LEGACY_CMD_KEY.matcher(text);
    int count = 0;
    while (matcher.find()) {
      count++;
    }
    return count;
  }

  /** 把每一个行首 {@code commands:} 换成 {@code cmd:}，其余字符原样保留 */
  private static String renameCommandKeys(String text) {
    Matcher matcher = LEGACY_CMD_KEY.matcher(text);
    StringBuilder out = new StringBuilder(text.length());
    while (matcher.find()) {
      matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(1) + "cmd" + matcher.group(2)));
    }
    matcher.appendTail(out);
    return out.toString();
  }

  /** 写入或更新 {@code version} 行 */
  private static String writeVersion(String text, int version) {
    Matcher matcher = VERSION_LINE.matcher(text);
    if (matcher.find()) {
      StringBuilder out = new StringBuilder(text.length());
      matcher.appendReplacement(out, Matcher.quoteReplacement("version: " + version));
      matcher.appendTail(out);
      return out.toString();
    }
    StringBuilder out = new StringBuilder(text);
    if (!text.isEmpty() && !text.endsWith("\n")) {
      out.append('\n');
    }
    out.append("version: ").append(version).append('\n');
    return out.toString();
  }

  private static Path backupPath(Path file) {
    return file.resolveSibling(file.getFileName() + ".v1.bak");
  }

  /** 先写临时文件再替换，避免中途失败留下半截配置 */
  private static void writeAtomically(Path file, String content) throws IOException {
    Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
    try {
      Files.writeString(tmp, content, StandardCharsets.UTF_8);
      try {
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException e) {
      Files.deleteIfExists(tmp);
      throw e;
    }
  }
}
