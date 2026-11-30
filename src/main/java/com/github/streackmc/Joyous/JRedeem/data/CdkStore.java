package com.github.streackmc.Joyous.JRedeem.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

import com.github.streackmc.Joyous.utils.jlogger;

/**
 * 兑换码存储（{@code models/CDKs.json}）
 * <p>
 * 整个文件是一个数组，一条 CDK 一个对象，字段见 {@link Cdk#toMap()}。
 * 每条里还带一份 {@code records}（UUID → 领取记录），这是「谁领过、领了几次」的唯一权威来源，
 * 也决定了玩家能不能再领——{@code has_fulfill} 只是总数，代替不了它。
 * 内存里按 <b>小写口令</b> 建索引，因为玩家手打口令时大小写几乎全靠猜；
 * 落盘时仍写原始大小写。
 * <p>
 * 解析用 json-simple（项目已有依赖），序列化则是手写的固定结构输出——字段就这么几个，
 * 自己拼能保证文件始终是缩进可读的，而不是挤成一行。
 * <p>
 * ⚠️ 文件解析失败时标记 {@code loadFailed} 并<b>拒绝后续写入</b>：损坏的文件绝不能
 * 被一份空表覆盖掉，那等于把玩家的兑换码全删了。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class CdkStore {

  private static final Map<String, Cdk> BY_CODE = new LinkedHashMap<>();
  private static Path file;
  private static boolean loadFailed;

  private CdkStore() {
  }

  /** 绑定文件并载入 */
  public static void init(Path path) {
    file = path;
    reload();
  }

  /** 重新从磁盘载入（覆盖内存） */
  public static void reload() {
    BY_CODE.clear();
    loadFailed = false;
    if (file == null) {
      return;
    }
    if (Files.notExists(file)) {
      jlogger.debug("JRedeem 兑换码文件不存在，将从空表开始：%s", file);
      return;
    }
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      loadFailed = true;
      jlogger.err("JRedeem 无法读取兑换码文件：%s", e.getLocalizedMessage(), e);
      return;
    }
    if (text.isBlank()) {
      return;
    }
    try {
      Object parsed = new JSONParser().parse(text);
      if (!(parsed instanceof JSONArray array)) {
        loadFailed = true;
        jlogger.err("JRedeem 兑换码文件顶层必须是数组，已放弃载入（不会覆盖原文件）：%s", file);
        return;
      }
      for (Object row : array) {
        if (!(row instanceof JSONObject object)) {
          continue;
        }
        Cdk cdk = Cdk.fromMap(object);
        if (cdk.code().isBlank()) {
          jlogger.warn("JRedeem 跳过一条没有 cdk 字段的记录：%s", object);
          continue;
        }
        BY_CODE.put(key(cdk.code()), cdk);
      }
      jlogger.debug("JRedeem 已载入 %s 个兑换码", BY_CODE.size());
    } catch (Exception e) {
      loadFailed = true;
      BY_CODE.clear();
      jlogger.err("JRedeem 兑换码文件解析失败（不会覆盖原文件）：%s", e.toString(), e);
    }
  }

  /** 全部兑换码（按创建时间升序） */
  public static List<Cdk> all() {
    List<Cdk> out = new ArrayList<>(BY_CODE.values());
    out.sort((a, b) -> Long.compare(a.created(), b.created()));
    return out;
  }

  /** 按口令查找；大小写不敏感 */
  public static Cdk find(String code) {
    if (code == null) {
      return null;
    }
    return BY_CODE.get(key(code));
  }

  public static boolean exists(String code) {
    return find(code) != null;
  }

  /** 只改内存，落盘由调用方负责 */
  public static void put(Cdk cdk) {
    if (cdk == null || cdk.code().isBlank()) {
      return;
    }
    BY_CODE.put(key(cdk.code()), cdk);
  }

  /** 只从内存删除，不落盘（用于「写盘失败后撤销刚才的 put」） */
  public static void discard(String code) {
    if (code != null) {
      BY_CODE.remove(key(code));
    }
  }

  /** 删除并立即落库 */
  public static boolean remove(String code) {
    Cdk removed = BY_CODE.remove(key(code));
    if (removed == null) {
      return false;
    }
    if (!save()) {
      // 落库失败：把内存改回去，保持与磁盘一致
      BY_CODE.put(key(removed.code()), removed);
      return false;
    }
    return true;
  }

  /**
   * 写盘
   *
   * @return 是否成功；文件此前解析失败时一律返回 false（不覆盖）
   */
  public static boolean save() {
    if (file == null) {
      return false;
    }
    if (loadFailed) {
      jlogger.warn("JRedeem 拒绝写入兑换码文件：此前载入失败，覆盖会丢失数据。请先修好 %s", file);
      return false;
    }
    try {
      Files.createDirectories(file.getParent());
      writeAtomically(file, serialize());
      return true;
    } catch (IOException e) {
      jlogger.err("JRedeem 无法保存兑换码文件：%s", e.getLocalizedMessage(), e);
      return false;
    }
  }

  public static boolean loadFailed() {
    return loadFailed;
  }

  public static Path file() {
    return file;
  }

  // ──────────────────────────────────────────────
  // 序列化
  // ──────────────────────────────────────────────

  private static String serialize() {
    List<Cdk> list = all();
    if (list.isEmpty()) {
      return "[]\n";
    }
    StringBuilder sb = new StringBuilder(256 + list.size() * 256);
    sb.append("[\n");
    for (int i = 0; i < list.size(); i++) {
      appendCdk(sb, list.get(i));
      sb.append(i == list.size() - 1 ? "\n" : ",\n");
    }
    sb.append("]\n");
    return sb.toString();
  }

  private static void appendCdk(StringBuilder sb, Cdk cdk) {
    RedeemReward reward = cdk.reward();
    sb.append("  {\n");
    sb.append("    \"cdk\": ").append(json(cdk.code())).append(",\n");
    sb.append("    \"created\": ").append(cdk.created()).append(",\n");
    sb.append("    \"expires\": ").append(cdk.expires()).append(",\n");
    sb.append("    \"rewards\": {\n");

    sb.append("      \"cmd\": ");
    appendStringArray(sb, reward.cmd(), "      ");
    sb.append(",\n");

    sb.append("      \"item\": ");
    if (reward.item().isEmpty()) {
      sb.append("[]");
    } else {
      sb.append("[\n");
      for (int i = 0; i < reward.item().size(); i++) {
        sb.append("        ").append(jsonObject(reward.item().get(i).toMap()));
        sb.append(i == reward.item().size() - 1 ? "\n" : ",\n");
      }
      sb.append("      ]");
    }
    sb.append("\n    },\n");

    sb.append("    \"max_fulfill\": ").append(cdk.maxFulfill()).append(",\n");
    sb.append("    \"has_fulfill\": ").append(cdk.hasFulfill()).append(",\n");
    sb.append("    \"max_per_player\": ").append(cdk.maxPerPlayer()).append(",\n");
    sb.append("    \"records\": ");
    appendRecords(sb, cdk);
    sb.append("\n  }");
  }

  /**
   * 领取记录：一人一行，键是 UUID
   * <p>
   * 刻意不写成数组再在代码里按 UUID 去重——直接以 UUID 为键，文件本身就是唯一的索引，
   * 也不会出现同一个玩家两条记录这种脏数据。
   */
  private static void appendRecords(StringBuilder sb, Cdk cdk) {
    List<RedeemRecord> rows = cdk.recordList();
    if (rows.isEmpty()) {
      sb.append("{}");
      return;
    }
    sb.append("{\n");
    for (int i = 0; i < rows.size(); i++) {
      RedeemRecord record = rows.get(i);
      sb.append("      ").append(json(record.player().toString())).append(": {");
      sb.append("\"name\": ").append(json(record.name()));
      sb.append(", \"count\": ").append(record.count());
      sb.append(", \"first\": ").append(record.first());
      sb.append(", \"last\": ").append(record.last());
      sb.append('}');
      sb.append(i == rows.size() - 1 ? "\n" : ",\n");
    }
    sb.append("    }");
  }

  private static void appendStringArray(StringBuilder sb, List<String> values, String indent) {
    if (values.isEmpty()) {
      sb.append("[]");
      return;
    }
    sb.append("[\n");
    for (int i = 0; i < values.size(); i++) {
      sb.append(indent).append("  ").append(json(values.get(i)));
      sb.append(i == values.size() - 1 ? "\n" : ",\n");
    }
    sb.append(indent).append("]");
  }

  /** 单层对象（物品条目），值只可能是字符串或数字 */
  private static String jsonObject(Map<String, Object> map) {
    StringBuilder sb = new StringBuilder("{");
    boolean first = true;
    for (Map.Entry<String, Object> entry : map.entrySet()) {
      if (!first) {
        sb.append(", ");
      }
      first = false;
      sb.append(json(entry.getKey())).append(": ");
      Object value = entry.getValue();
      if (value instanceof Number number) {
        sb.append(number);
      } else {
        sb.append(json(value == null ? "" : value.toString()));
      }
    }
    return sb.append('}').toString();
  }

  /** JSON 字符串字面量（引号 + 必要转义） */
  private static String json(String raw) {
    StringBuilder sb = new StringBuilder(raw.length() + 2);
    sb.append('"');
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      switch (c) {
        case '"' -> sb.append("\\\"");
        case '\\' -> sb.append("\\\\");
        case '\n' -> sb.append("\\n");
        case '\r' -> sb.append("\\r");
        case '\t' -> sb.append("\\t");
        case '\b' -> sb.append("\\b");
        case '\f' -> sb.append("\\f");
        default -> {
          if (c < 0x20) {
            sb.append(String.format("\\u%04x", (int) c));
          } else {
            sb.append(c);
          }
        }
      }
    }
    return sb.append('"').toString();
  }

  private static String key(String code) {
    return code.trim().toLowerCase(Locale.ROOT);
  }

  private static void writeAtomically(Path target, String content) throws IOException {
    Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
    try {
      Files.writeString(tmp, content, StandardCharsets.UTF_8);
      try {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException e) {
      Files.deleteIfExists(tmp);
      throw e;
    }
  }
}
