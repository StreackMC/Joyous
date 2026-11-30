package com.github.streackmc.Joyous.utils.interact;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.StreackLib.utils.MCColor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * 文本处理
 * <p>
 * 交互层里所有「把带颜色码的字符串变成组件」的地方都走这里，容器界面与文本输入共用一份。
 *
 * <p>
 * <b>为什么必须显式关掉斜体</b>：{@code §r} 只把装饰设成 {@code NOT_SET}，而原版渲染物品名、
 * 悬浮文本与聊天消息时会把「未设置」按「启用」处理，于是文本莫名其妙变斜体。
 * 这里把未显式设置的装饰一律写成 {@code false}；显式写了 {@code §l} 之类的仍然保留。
 *
 * @author Neonai
 * @since 0.4.0
 */
public final class Text {

  private Text() {
  }

  /**
   * 把带 {@code &} 或 {@code §} 颜色码的字符串转成组件
   *
   * @param colorized 原始文本，可为 null
   */
  public static Component legacy(@Nullable String colorized) {
    return ensureReset(
        LegacyComponentSerializer.legacySection().deserialize(colorized == null ? "" : colorized));
  }

  /**
   * 把配置里的 {@code &} 颜色码转成 {@code §}，不做任何组件化
   * <p>
   * 这是「配置文本 → 可交给 {@link #legacy(String)} 的字符串」的唯一入口。
   * 配置里普遍写 {@code &6}，直接丢给 {@code legacySection()} 会被当成普通字符原样显示，
   * 所以凡是来自配置文件的文本都先过一遍这里。
   *
   * @param raw 原始文本，可为 null
   */
  public static String colorize(@Nullable String raw) {
    return MCColor.parse(raw == null ? "" : raw);
  }

  /**
   * 配置文本的完整解析：PAPI 占位符 → {@code &} 颜色码 → {@code §} 字符串
   * <p>
   * 专供「玩家看着的文本」：物品名、Lore、界面标题。玩家为 null 时占位符里与玩家无关的部分
   * 仍然解析，玩家相关的那部分由具体实现决定（通常保持原样）。
   *
   * @param player 解析上下文，可为 null
   * @param raw    原始文本
   */
  public static String resolve(@Nullable Player player, @Nullable String raw) {
    return colorize(i18n.getPHparsed(player, raw == null ? "" : raw));
  }

  /**
   * 配置文本 → 组件：PAPI + 颜色码 + 显式关掉未设置的装饰
   * <p>
   * 与 {@link #legacy(String)} 的区别只有一条：接受 {@code &} 写法并解析 PAPI。凡是内容来自
   * 配置（而不是已经过 {@code i18n.tr} 的翻译文本）的地方都应该用它。
   *
   * @param player 解析上下文，可为 null
   * @param raw    原始文本
   */
  public static Component component(@Nullable Player player, @Nullable String raw) {
    return legacy(resolve(player, raw));
  }

  /**
   * 配置文本列表 → 组件列表（Lore 用）
   *
   * @param player 解析上下文，可为 null
   * @param raw    原始文本列表，可为 null 或含 null 项（跳过）
   */
  public static List<Component> components(@Nullable Player player, @Nullable List<String> raw) {
    if (raw == null || raw.isEmpty()) {
      return List.of();
    }
    List<Component> out = new ArrayList<>(raw.size());
    for (String line : raw) {
      if (line == null) {
        continue;
      }
      out.add(component(player, line));
    }
    return out;
  }

  /**
   * 界面标题等需要解析占位符的文本：先过 PAPI，再转组件
   *
   * @param player 用于解析玩家相关占位符，可为 null
   * @param raw    原始文本
   */
  public static Component title(@Nullable Player player, @Nullable String raw) {
    return component(player, raw);
  }

  /** 确保未显式设置的文字装饰为 false */
  private static Component ensureReset(Component component) {
    var style = component.style();
    return component.style(s -> {
      for (TextDecoration dec : TextDecoration.values()) {
        if (style.decoration(dec) == TextDecoration.State.NOT_SET) {
          s.decoration(dec, false);
        }
      }
    });
  }
}
