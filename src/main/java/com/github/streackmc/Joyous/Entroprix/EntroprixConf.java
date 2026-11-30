package com.github.streackmc.Joyous.Entroprix;

import com.github.streackmc.StreackLib.types.SConfig;

/**
 * 抽卡结果的展示参数
 * <p>
 * 全部来自 {@code models/Entroprix.yml} 的 {@code display} 段。缺失时一律回落默认值，
 * 这样老配置文件不升级也能正常跑（只是表现按默认来）。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class EntroprixConf {

  private EntroprixConf() {
  }

  private static SConfig conf() {
    return EntroprixMain.poolList;
  }

  // ──────────────────────────────────────────────
  // 进度弹窗
  // ──────────────────────────────────────────────

  /** 全局默认：抽到奖励时是否弹进度窗（奖励可用 {@code advancement} 单独覆盖） */
  public static boolean advancement() {
    SConfig conf = conf();
    return conf == null || conf.getBoolean("display.advancement", true);
  }

  // ──────────────────────────────────────────────
  // 搜索弹窗
  // ──────────────────────────────────────────────

  /** 是否把 item 奖励改成搜索式弹窗展示 */
  public static boolean chestui() {
    SConfig conf = conf();
    return conf != null && conf.getBoolean("display.chestui.enabled", false);
  }

  /** 是否启用「紧急着色」：剩最后几秒时切成该档位的颜色 */
  public static boolean urgent() {
    SConfig conf = conf();
    return conf == null || conf.getBoolean("display.chestui.urgent", true);
  }

  /** 紧急着色窗口（秒）；关闭或 <= 0 表示不做紧急着色 */
  public static double urgentSeconds() {
    if (!urgent()) {
      return 0.0;
    }
    SConfig conf = conf();
    return conf == null ? 1.0 : Math.max(0.0, conf.getDouble("display.chestui.urgent-seconds", 1.0));
  }

  /** 搜索动画刷新间隔（刻） */
  public static long updateIntervalTicks() {
    SConfig conf = conf();
    long value = conf == null ? 2L : conf.getLong("display.chestui.update-interval-ticks", 2L);
    return Math.max(1L, value);
  }

  /** 弹窗标题 */
  public static String title() {
    SConfig conf = conf();
    return conf == null ? "&8熵流 · 卡池结果" : conf.getString("display.chestui.title", "&8熵流 · 卡池结果");
  }

  /** 占位玻璃板与分隔条的显示名 */
  public static String separatorName() {
    SConfig conf = conf();
    return conf == null ? " " : conf.getString("display.chestui.separator-name", " ");
  }

  // ──────────────────────────────────────────────
  // 三类档位
  // ──────────────────────────────────────────────

  /** 档位配色（{@code &} 写法，使用时再交给 {@code MCColor.parse}） */
  public static String kindColor(RewardKind kind) {
    SConfig conf = conf();
    String fallback = switch (kind) {
      case UP -> "&6";
      case NORMAL -> "&b";
      default -> "&f";
    };
    if (conf == null) {
      return fallback;
    }
    return conf.getString("display.kinds." + kind.key() + ".color", fallback);
  }

  /** 档位名称（编辑器里显示用） */
  public static String kindLabel(RewardKind kind) {
    SConfig conf = conf();
    String fallback = switch (kind) {
      case UP -> "大保底";
      case NORMAL -> "小保底";
      default -> "普通";
    };
    if (conf == null) {
      return fallback;
    }
    return conf.getString("display.kinds." + kind.key() + ".name", fallback);
  }

  /** 该档位的单个奖励揭晓时长（秒） */
  public static double kindSearchSeconds(RewardKind kind) {
    SConfig conf = conf();
    double fallback = switch (kind) {
      case UP -> 4.0;
      case NORMAL -> 2.5;
      default -> 1.5;
    };
    if (conf == null) {
      return fallback;
    }
    return Math.max(0.0, conf.getDouble("display.kinds." + kind.key() + ".search-seconds", fallback));
  }
}
