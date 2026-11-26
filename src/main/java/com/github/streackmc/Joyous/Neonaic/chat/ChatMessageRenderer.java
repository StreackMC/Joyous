package com.github.streackmc.Joyous.Neonaic.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.StreackLib.utils.MCColor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * 聊天格式渲染（{@code Neonaic.yml} 的 {@code *-msg / *-cover / *-click}）。
 * <p>
 * 占位符：{@code [msg]} 聊天内容、{@code [name]} Bot 名、{@code [subname]} Bot 副名、
 * {@code [user]} 消息来源展示名（群服互联已绑定时为 MC 玩家名）、
 * {@code [nickname]} 消息来源在聊天软件侧的原始昵称；
 * 同时支持 PlaceholderAPI 与 {@code &} 颜色码。
 * <p>
 * 单遍替换：{@code msg} 里若含有形如 {@code [name]} 的文本不会被二次替换。
 *
 * @since 0.3.0
 */
public final class ChatMessageRenderer {

  private static final Pattern TOKEN = Pattern.compile("\\[(msg|name|subname|user|nickname)\\]");

  private ChatMessageRenderer() {
  }

  /**
   * 渲染一条聊天消息为组件。
   *
   * @param player   用于解析 PlaceholderAPI 的上下文玩家（可为 null）
   * @param format   格式串
   * @param msg      聊天内容
   * @param name     Bot 名
   * @param subname  Bot 副名
   * @param user     消息来源展示名（群服互联已绑定时为 MC 玩家名，否则为聊天昵称）
   * @param cover    悬浮提示（多行，可为空；同样支持上述 token 与 PlaceholderAPI）
   * @param clickCmd 点击动作类型（none/url/menu/cmd/op/con/copy），可为空
   * @param clickArg 点击动作参数
   */
  public static Component render(@Nullable Player player, String format, String msg, String name, String subname,
      String user, String cover, String clickCmd, String clickArg) {
    return render(player, format, msg, name, subname, user, "", cover, clickCmd, clickArg);
  }

  /**
   * 渲染一条聊天消息为组件（支持 {@code [nickname]}）。
   *
   * @param nickname 消息来源在聊天软件侧的原始昵称（用于群服互联已绑定时保留可辨识信息），可为空
   */
  public static Component render(@Nullable Player player, String format, String msg, String name, String subname,
      String user, String nickname, String cover, String clickCmd, String clickArg) {
    String safeFormat = format == null ? "" : format;
    Component base = toComponent(player, substitute(safeFormat, msg, name, subname, user, nickname));

    if (cover != null && !cover.isBlank()) {
      Component hover = toComponent(player, substitute(cover, msg, name, subname, user, nickname));
      base = base.hoverEvent(HoverEvent.showText(hover));
    }

    ClickEvent click = buildClick(clickCmd, clickArg);
    if (click != null) {
      base = base.clickEvent(click);
    }
    return base;
  }

  /**
   * 渲染为「一行一个组件」。
   * <p>
   * Neonaic 的消息可能带换行（AI 回复、跨平台同步、命令输出都会），而 MC 的聊天
   * 一条消息只占一行、文本里的 {@code \n} 不会换行，因此这里按换行符切开，
   * 交由调用方逐行发送。颜色/悬浮/点击等样式在切分时按原顺序继承，不会串行。
   *
   * @return 逐行组件；没有换行时只含一个元素，与 {@link #render} 等价
   */
  public static List<Component> renderLines(@Nullable Player player, String format, String msg, String name,
      String subname, String user, String nickname, String cover, String clickCmd, String clickArg) {
    return splitLines(render(player, format, msg, name, subname, user, nickname, cover, clickCmd, clickArg));
  }

  /** 把含有 {@code \n} 的组件拆成多行，每行保留原本的样式 */
  static List<Component> splitLines(Component component) {
    List<Component> pieces = new ArrayList<>();
    flatten(component.compact(), pieces);

    List<Component> lines = new ArrayList<>();
    TextComponent.Builder current = Component.text();
    boolean wrapped = false;
    for (Component piece : pieces) {
      if (!(piece instanceof TextComponent text)) {
        current.append(piece); // 非文本组件无法按字符切分，整体保留在当前行
        continue;
      }
      String[] parts = text.content().split("\\r\\n|\\r|\\n", -1);
      for (int i = 0; i < parts.length; i++) {
        if (i > 0) {
          lines.add(current.build());
          current = Component.text();
          wrapped = true;
        }
        if (!parts[i].isEmpty()) {
          current.append(Component.text(parts[i], text.style()));
        }
      }
    }
    if (!wrapped) {
      return List.of(component);
    }
    lines.add(current.build());
    return lines;
  }

  /**
   * 按渲染顺序展开为「叶子片段」：文本组件拆成自身内容，其余组件视为不可分原子。
   * <p>
   * 调用前必须已 {@link Component#compact()}，否则子组件会丢掉父级样式。
   */
  private static void flatten(Component component, List<Component> out) {
    if (component instanceof TextComponent text) {
      if (!text.content().isEmpty()) {
        out.add(Component.text(text.content(), text.style()));
      }
      for (Component child : text.children()) {
        flatten(child, out);
      }
      return;
    }
    out.add(component);
  }

  /** 构造点击事件；无动作时返回 null */
  public static ClickEvent buildClick(String cmd, String arg) {
    if (cmd == null || cmd.isBlank() || "none".equalsIgnoreCase(cmd)) return null;
    String a = arg == null ? "" : arg.trim();
    switch (cmd.toLowerCase()) {
      case "url":
        return a.isEmpty() ? null : ClickEvent.openUrl(a);
      case "menu":
        return ClickEvent.runCommand(a.isEmpty() ? "/jmenu" : "/jmenu open " + a);
      case "cmd":
      case "op":
      case "con":
        return a.isEmpty() ? null : ClickEvent.runCommand(a);
      case "copy":
        return a.isEmpty() ? null : ClickEvent.copyToClipboard(a);
      default:
        return a.isEmpty() ? null : ClickEvent.runCommand(a);
    }
  }

  /** 用单遍替换填充 token，避免内容中的伪 token 被二次替换 */
  static String substitute(String format, String msg, String name, String subname, String user) {
    return substitute(format, msg, name, subname, user, "");
  }

  /** 用单遍替换填充 token（含 {@code [nickname]}），避免内容中的伪 token 被二次替换 */
  static String substitute(String format, String msg, String name, String subname, String user, String nickname) {
    Matcher m = TOKEN.matcher(format);
    StringBuilder sb = new StringBuilder();
    while (m.find()) {
      String value = switch (m.group(1)) {
        case "msg" -> msg;
        case "name" -> name;
        case "subname" -> subname;
        case "user" -> user;
        case "nickname" -> nickname;
        default -> "";
      };
      m.appendReplacement(sb, Matcher.quoteReplacement(value == null ? "" : value));
    }
    m.appendTail(sb);
    return sb.toString();
  }

  /** PAPI + 颜色码 → 组件 */
  private static Component toComponent(@Nullable Player player, String text) {
    String parsed = Joyous.i18n.getPHparsed(player, text);
    return LegacyComponentSerializer.legacySection().deserialize(MCColor.parse(parsed));
  }
}
