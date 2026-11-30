package com.github.streackmc.Joyous.Entroprix;

import org.bukkit.Material;

/**
 * 奖励档位
 * <p>
 * 与配置里 {@code guarantee} 字段的取值一一对应：0 = 普通、1 = 小保底、2 = 大保底。
 * 档位决定两件事：抽卡时的权重归属，以及搜索弹窗里的配色与搜索时长。
 *
 * @author Neonai
 * @since 0.4.1
 */
public enum RewardKind {

  /** 普通奖励（{@code guarantee: 0} 或不写） */
  COMMON(0, "common"),
  /** 小保底奖励（{@code guarantee: 1}） */
  NORMAL(1, "normal"),
  /** 大保底奖励（{@code guarantee: 2}） */
  UP(2, "up");

  private final int code;
  private final String key;

  RewardKind(int code, String key) {
    this.code = code;
    this.key = key;
  }

  /** 配置里 {@code guarantee} 的取值 */
  public int code() {
    return code;
  }

  /** 配置里 {@code display.kinds.<key>} 的键名 */
  public String key() {
    return key;
  }

  /** 由 {@code guarantee} 取值反查档位；未知值按普通处理 */
  public static RewardKind of(int code) {
    return switch (code) {
      case 2 -> UP;
      case 1 -> NORMAL;
      default -> COMMON;
    };
  }

  /** 档位配色（已转成 {@code §} 颜色码） */
  public String color() {
    return EntroprixConf.kindColor(this);
  }

  /** 单个奖励在搜索弹窗里的揭晓时长（秒） */
  public double searchSeconds() {
    return EntroprixConf.kindSearchSeconds(this);
  }

  /**
   * 「进入紧急窗口」时占位玻璃板的材质
   * <p>
   * 直接由配置的颜色码推出来：{@code &c} → 红色玻璃板、{@code &6} → 橙色玻璃板……
   * 让「颜色」这一个配置项同时决定文字与玻璃板，不再要求管理员两边各写一遍。
   */
  public Material glass() {
    String color = color();
    char code = 'f';
    for (int i = 0; i + 1 < color.length(); i++) {
      if (color.charAt(i) == '\u00a7') {
        code = Character.toLowerCase(color.charAt(i + 1));
      }
    }
    return switch (code) {
      case '0' -> Material.BLACK_STAINED_GLASS_PANE;
      case '1' -> Material.BLUE_STAINED_GLASS_PANE;
      case '2' -> Material.GREEN_STAINED_GLASS_PANE;
      case '3' -> Material.CYAN_STAINED_GLASS_PANE;
      case '4' -> Material.RED_STAINED_GLASS_PANE;
      case '5' -> Material.PURPLE_STAINED_GLASS_PANE;
      case '6' -> Material.ORANGE_STAINED_GLASS_PANE;
      case '7' -> Material.LIGHT_GRAY_STAINED_GLASS_PANE;
      case '8' -> Material.GRAY_STAINED_GLASS_PANE;
      case '9' -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
      case 'a' -> Material.LIME_STAINED_GLASS_PANE;
      case 'b' -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
      case 'c' -> Material.RED_STAINED_GLASS_PANE;
      case 'd' -> Material.PINK_STAINED_GLASS_PANE;
      case 'e' -> Material.YELLOW_STAINED_GLASS_PANE;
      default -> Material.WHITE_STAINED_GLASS_PANE;
    };
  }
}
