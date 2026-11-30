package com.github.streackmc.Joyous.Entroprix;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import javax.annotation.Nullable;

import org.bukkit.Material;

import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.StreackLib.types.SConfig;

/**
 * 抽卡结果的展示参数
 * <p>
 * 全部来自 {@code models/Entroprix.yml} 的 {@code display} 段。缺失时一律回落默认值，
 * 这样老配置文件不升级也能正常跑（只是表现按默认来）。
 * <p>
 * 占位物品（玻璃板）的参数刻意与 JwardChest 的 {@code placeholder} 段保持同款键名：
 * {@code name} / {@code lore} / {@code item-model} / {@code none-rarity}，档位则各自声明
 * {@code id}（占位材质）、{@code color}（文字颜色）、{@code item-model}（占位模型）。
 * 这样两边的资源包约定一致，管理员也不需要为同一件事记两套写法。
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

  // ──────────────────────────────────────────────
  // 展示顺序与倒计时抖动
  // ──────────────────────────────────────────────

  /**
   * 是否按档位重排展示顺序
   * <p>
   * 开启后弹窗里固定按「大保底 → 小保底 → 普通」排列；同档位之间保持抽出的先后顺序
   * （稳定排序）。只影响展示顺序，发放的东西一件不少、一件不多。
   *
   * @since 0.4.2
   */
  public static boolean autoSort() {
    SConfig conf = conf();
    return conf != null && conf.getBoolean("display.chestui.auto-sort", false);
  }

  /**
   * 倒计时时长的抖动方式
   *
   * @since 0.4.2
   */
  public enum JitterMode {
    /** 不抖动：{@code none}、{@code null} 以及任何认不出来的值都落到这里 */
    NONE,
    /** 每格围绕原值做一次均匀随机 */
    RANDOM;

    static JitterMode parse(@Nullable String raw) {
      return raw != null && "random".equalsIgnoreCase(raw.trim()) ? RANDOM : NONE;
    }
  }

  /**
   * 当前生效的抖动方式
   *
   * @since 0.4.2
   */
  public static JitterMode jitterMode() {
    SConfig conf = conf();
    return conf == null ? JitterMode.NONE
        : JitterMode.parse(conf.getString("display.chestui.jitter-mode", "none"));
  }

  /**
   * 抖动幅度上限（即配置的 0~1 小数），超出范围按边界钳住；0 表示不抖动
   *
   * @since 0.4.2
   */
  public static double jitterRange() {
    SConfig conf = conf();
    if (conf == null) {
      return 0.0;
    }
    return Math.min(1.0, Math.abs(conf.getDouble("display.chestui.jitter-range", 0.0)));
  }

  /**
   * 给一个时长加邻域随机抖动
   * <p>
   * 约束是 {@code |(抖动后 - 原) / 原| <= jitterRange()}：以原值为中心、上下各取
   * {@code range} 比例的均匀随机。原值 {@code <= 0}、未启用抖动或幅度为 0 时原样返回。
   * <p>
   * 搜索时长与紧急窗口各调用一次，因此同一个格子的两个时长互不相关——这正是想要的效果：
   * 有的格子先变红再慢慢揭晓，有的格子几乎不红就出来了。
   *
   * @since 0.4.2
   */
  public static double jitter(double seconds) {
    if (seconds <= 0.0 || jitterMode() != JitterMode.RANDOM) {
      return seconds;
    }
    double range = jitterRange();
    if (range <= 0.0) {
      return seconds;
    }
    double factor = ThreadLocalRandom.current().nextDouble(-range, range);
    return Math.max(0.0, seconds * (1.0 + factor));
  }

  /** 弹窗标题 */
  public static String title() {
    SConfig conf = conf();
    return conf == null ? "&8熵流 · 卡池结果" : conf.getString("display.chestui.title", "&8熵流 · 卡池结果");
  }

  // ──────────────────────────────────────────────
  // 占位物品（与 JwardChest 的 placeholder 段同款）
  // ──────────────────────────────────────────────

  /**
   * 「搜索中」占位的名字模板
   * <p>
   * {@code %s} 是剩余秒数。模板里<b>不写颜色码</b>时，插件会按当前阶段自动加颜色：
   * 平时用 {@link #placeholderColor()}，进入紧急窗口后用该档位的 {@link #kindColor(RewardKind)}。
   * 模板里自己写了颜色码就以模板为准（插件不再追加）。
   */
  public static String placeholderName() {
    SConfig conf = conf();
    return conf == null ? "%s s" : conf.getString("display.chestui.placeholder.name", "%s s");
  }

  /** 「搜索中」占位的 Lore（每行都支持颜色码与 PAPI）；没配置时沿用语言文件里的那句 */
  public static List<String> placeholderLore() {
    SConfig conf = conf();
    if (conf == null) {
      return List.of(i18n.tr("entroprix.gui.searching"));
    }
    return conf.getListOfString("display.chestui.placeholder.lore",
        List.of(i18n.tr("entroprix.gui.searching")));
  }

  /** 所有占位物品共用的 {@code item_model} 键；空串表示不写该组件 */
  public static String placeholderItemModel() {
    SConfig conf = conf();
    String raw = conf == null ? "" : conf.getString("display.chestui.placeholder.item-model", "");
    return raw == null ? "" : raw.trim();
  }

  /** 写在 {@code custom_model_data.strings[0]} 里、表示「没有品质」的值（分隔条用） */
  public static String placeholderNoneRarity() {
    SConfig conf = conf();
    String raw = conf == null ? "none" : conf.getString("display.chestui.placeholder.none-rarity", "none");
    return raw == null || raw.isBlank() ? "none" : raw.trim();
  }

  /** 平时（未进入紧急窗口）的占位材质，缺省白色玻璃板 */
  public static Material placeholderMaterial() {
    return material("display.chestui.placeholder.id", Material.WHITE_STAINED_GLASS_PANE);
  }

  /** 平时的占位文字颜色，缺省白色 */
  public static String placeholderColor() {
    SConfig conf = conf();
    String raw = conf == null ? "&f" : conf.getString("display.chestui.placeholder.color", "&f");
    return raw == null || raw.isBlank() ? "&f" : raw.trim();
  }

  /**
   * 某一时刻「搜索中」占位的显示名
   *
   * @param kind     该格所属档位（{@code null} 表示不分档）
   * @param urgent   是否已进入紧急窗口
   * @param seconds  已格式化好的剩余秒数文本
   */
  public static String searchingName(@Nullable RewardKind kind, boolean urgent, String seconds) {
    String template = placeholderName();
    String text = format(template, seconds);
    boolean colored = hasColorCode(template);
    if (colored) {
      return text;
    }
    String color = urgent && kind != null ? kindColor(kind) : placeholderColor();
    return color + text;
  }

  // ──────────────────────────────────────────────
  // 分隔条
  // ──────────────────────────────────────────────

  /** 分隔条材质（第 1/5/6 行铺的那种玻璃板） */
  public static Material separatorMaterial() {
    return material("display.chestui.separator.id", Material.GRAY_STAINED_GLASS_PANE);
  }

  /** 分隔条显示名；兼容早期的 {@code separator-name} 单键写法 */
  public static String separatorName() {
    SConfig conf = conf();
    if (conf == null) {
      return " ";
    }
    String fallback = conf.getString("display.chestui.separator-name", " ");
    String raw = conf.getString("display.chestui.separator.name", fallback);
    return raw == null ? " " : raw;
  }

  /** 分隔条 Lore */
  public static List<String> separatorLore() {
    SConfig conf = conf();
    return conf == null ? List.of() : conf.getListOfString("display.chestui.separator.lore", List.of());
  }

  /** 分隔条自己的 {@code item_model}；空串表示不写（不与搜索占位共用） */
  public static String separatorItemModel() {
    SConfig conf = conf();
    String raw = conf == null ? "" : conf.getString("display.chestui.separator.item-model", "");
    return raw == null ? "" : raw.trim();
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
    String raw = conf.getString("display.kinds." + kind.key() + ".color", fallback);
    return raw == null || raw.isBlank() ? fallback : raw.trim();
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

  /**
   * 该档位进入紧急窗口后占位用的材质
   * <p>
   * 取 {@code display.kinds.<key>.id}；没写时按该档的颜色码推一个玻璃板，
   * 这样老配置（只有 color）不用改也能保持原来的观感。
   */
  public static Material kindGlass(RewardKind kind) {
    Material configured = materialOrNull("display.kinds." + kind.key() + ".id");
    return configured != null ? configured : glassOfColor(kindColor(kind));
  }

  /** 该档位占位的 {@code item_model}；没写时继承全局的 {@link #placeholderItemModel()} */
  public static String kindItemModel(RewardKind kind) {
    SConfig conf = conf();
    if (conf != null) {
      String raw = conf.getString("display.kinds." + kind.key() + ".item-model", "");
      if (raw != null && !raw.isBlank()) {
        return raw.trim();
      }
    }
    return placeholderItemModel();
  }

  // ──────────────────────────────────────────────
  // 取值工具
  // ──────────────────────────────────────────────

  private static Material material(String key, Material def) {
    Material found = materialOrNull(key);
    return found == null ? def : found;
  }

  @Nullable
  private static Material materialOrNull(String key) {
    SConfig conf = conf();
    if (conf == null) {
      return null;
    }
    String raw = conf.getString(key, "");
    if (raw == null || raw.isBlank()) {
      return null;
    }
    Material found = Material.matchMaterial(raw.trim());
    if (found == null) {
      jlogger.warn("Entroprix 配置 %s=[%s] 不是有效材质，已忽略", key, raw.trim());
    }
    return found;
  }

  private static boolean hasColorCode(@Nullable String text) {
    return text != null && (text.indexOf('&') >= 0 || text.indexOf('\u00a7') >= 0);
  }

  /** 把模板里的 {@code %s} 换成秒数；模板写坏（多处 %）时不抛异常，原样返回 */
  private static String format(String template, String seconds) {
    try {
      return String.format(Locale.ROOT, template, seconds);
    } catch (RuntimeException e) {
      jlogger.warn("Entroprix 占位名字模板 [%s] 无法格式化，已按原文显示：%s", template,
          e.getLocalizedMessage());
      return template + " " + seconds;
    }
  }

  /**
   * 由颜色码推一个玻璃板材质
   * <p>
   * 只作为「档位没配 {@code id}」时的兜底，让老配置继续用原来的配色。
   */
  private static Material glassOfColor(@Nullable String color) {
    char code = 'f';
    if (color != null) {
      for (int i = 0; i + 1 < color.length(); i++) {
        if (color.charAt(i) == '&' || color.charAt(i) == '\u00a7') {
          code = Character.toLowerCase(color.charAt(i + 1));
        }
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
