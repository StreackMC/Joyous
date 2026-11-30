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

  /** 档位配色（配置原样，可能是 {@code &} 写法；渲染时统一交给 {@code Text} 解析） */
  public String color() {
    return EntroprixConf.kindColor(this);
  }

  /** 单个奖励在搜索弹窗里的揭晓时长（秒） */
  public double searchSeconds() {
    return EntroprixConf.kindSearchSeconds(this);
  }

  /**
   * 「进入紧急窗口」时占位物品的材质
   * <p>
   * 取自 {@code display.kinds.<key>.id}；没配时按颜色码推一个玻璃板（老配置的兼容行为）。
   */
  public Material glass() {
    return EntroprixConf.kindGlass(this);
  }

  /**
   * 本档占位物品的 {@code item_model} 键
   * <p>
   * 没配时继承 {@code display.chestui.placeholder.item-model}；都为空表示不写该组件。
   */
  public String itemModel() {
    return EntroprixConf.kindItemModel(this);
  }
}
