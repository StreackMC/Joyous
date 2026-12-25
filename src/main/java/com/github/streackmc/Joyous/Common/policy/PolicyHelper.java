package com.github.streackmc.Joyous.Common.policy;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.Common.CommonMain;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.Joyous.utils.interact.PageArbiter;
import com.github.streackmc.Joyous.utils.interact.PagePriorityEnum;
import com.github.streackmc.StreackLib.types.SConfig;

/**
 * 用户协议等法律信息的交互入口
 * <p>
 * 配置在 {@code models/Common.yml} 的 {@code policyhelper} 段。玩家上线时若尚未同意，
 * 弹出一个箱子界面：第一行是标题按钮，中间是可点击阅读的协议链接，最后一行是同意 / 不同意。
 * 若上线瞬间界面被登录插件拦截（未登录玩家不能弹窗，会挡住聊天栏），则在玩家完成登录后
 * 第一次移动时补弹。
 * 点击链接会先关闭界面，再在聊天栏发一条可点击的链接（浏览器打开）并稍后自动重新弹窗；
 * 点「同意」记录阅读状态并继续游戏；点「不同意」会被请出服务器，直接关闭界面则重新弹窗。
 * <p>
 * 阅读状态由 {@link PolicyStore} 保存在 {@code models/Common/policyhelper.yml}，
 * 管理员可用 {@code /updatepolicy} 重置。
 *
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
public final class PolicyHelper {

  private PolicyHelper() {
  }

  // ──────────────────────────────────────────────
  // 配置读取
  // ──────────────────────────────────────────────

  /** 初始化阅读状态存储；模块启用时调用一次 */
  public static void init(java.nio.file.Path file) {
    PolicyStore.init(file);
  }

  @Nullable
  private static SConfig conf() {
    return CommonMain.conf;
  }

  /** 功能总开关；配置段缺失视为关闭 */
  public static boolean enabled() {
    SConfig conf = conf();
    return conf != null && conf.getBoolean("policyhelper.enabled", false);
  }

  /**
   * 读取协议条目列表
   * <p>
   * 每次现算，配置自动重载后立即生效。链接无效或缺失的条目会被跳过并记日志。
   */
  public static List<PolicyEntry> entries() {
    SConfig conf = conf();
    if (conf == null) {
      return List.of();
    }
    Object raw = conf.getSection("policyhelper").get("items");
    if (!(raw instanceof List<?> list)) {
      return List.of();
    }
    List<PolicyEntry> out = new ArrayList<>(list.size());
    for (Object row : list) {
      if (!(row instanceof Map<?, ?> map)) {
        continue;
      }
      String url = text(map.get("url"));
      if (url == null || !isWebUrl(url)) {
        jlogger.warn("policyhelper 跳过一条无效协议链接：%s", String.valueOf(url));
        continue;
      }
      Material icon = material(map.get("icon"), Material.PAPER, "policyhelper.items[].icon");
      List<String> lore = lines(map.get("lore"));
      boolean glint = bool(map.get("enchantment_glint"));
      out.add(new PolicyEntry(icon, lore, url, glint));
    }
    return out;
  }

  /** 弹窗外形（标题与三个按钮） */
  public static PolicyUi ui() {
    SConfig conf = conf();
    String title = conf == null ? null : text(conf.getSection("policyhelper.ui").get("title"));
    if (title == null) {
      title = i18n.tr("common.policyhelper.default_title");
    }
    PolicyUi.Button titleButton = button(conf, "policyhelper.ui.titlebtn", Material.BOOK,
        i18n.tr("common.policyhelper.default_title_lore"), false);
    PolicyUi.Button confirm = button(conf, "policyhelper.ui.confirm", Material.GREEN_WOOL,
        i18n.tr("common.policyhelper.default_confirm"), false);
    PolicyUi.Button cancel = button(conf, "policyhelper.ui.cancel", Material.RED_WOOL,
        i18n.tr("common.policyhelper.default_cancel"), false);
    return new PolicyUi(title, titleButton, confirm, cancel);
  }

  /**
   * 点击协议条目后、自动重新弹出协议界面的等待刻数
   * <p>
   * 配置 {@code policyhelper.ui.link-reopen-ticks}，默认 100 刻（5 秒）；钳在 20~600 刻之间，
   * 既给玩家留出点击聊天栏链接的时间，也不至于把聊天栏晾太久。
   */
  public static long linkReopenTicks() {
    SConfig conf = conf();
    if (conf == null) {
      return 100L;
    }
    Object raw = conf.getSection("policyhelper.ui").get("link-reopen-ticks");
    long value = 100L;
    if (raw instanceof Number number) {
      value = number.longValue();
    } else if (raw != null) {
      try {
        value = Long.parseLong(String.valueOf(raw).trim());
      } catch (NumberFormatException ignored) {
        // 无效值按默认
      }
    }
    return Math.max(20L, Math.min(600L, value));
  }

  /** 功能启用且至少有一条有效协议时才算可用 */
  public static boolean available() {
    return enabled() && !entries().isEmpty();
  }

  // ──────────────────────────────────────────────
  // 阅读状态
  // ──────────────────────────────────────────────

  static boolean isAccepted(UUID playerId) {
    return PolicyStore.isAccepted(playerId);
  }

  static void markAccepted(UUID playerId) {
    PolicyStore.accept(playerId);
  }

  /** 重置所有玩家的阅读状态（含离线玩家；离线者下次上线时重新弹窗） */
  static void resetAll() {
    PolicyStore.resetAll();
  }

  /** 重置某个玩家的阅读状态 */
  static void reset(UUID playerId) {
    PolicyStore.reset(playerId);
  }

  // ──────────────────────────────────────────────
  // 等待「登录完成后的首次移动」再弹窗
  // ──────────────────────────────────────────────

  /** 弹窗被外部取消后，至少隔多久才在下次移动时重试（毫秒） */
  private static final long RETRY_COOLDOWN_MS = 1000L;

  /** 等待「移动后补弹」的玩家 → 上次弹窗被取消的时刻 */
  private static final Map<UUID, Long> AWAITING_MOVE = new ConcurrentHashMap<>();

  /** 是否有玩家在等待「移动后补弹」；移动事件先查这个，空集合时为 O(1) 快速返回 */
  public static boolean hasAwaitingMove() {
    return !AWAITING_MOVE.isEmpty();
  }

  /** 该玩家是否在等待「移动后补弹」 */
  public static boolean isAwaitingMove(UUID playerId) {
    return AWAITING_MOVE.containsKey(playerId);
  }

  /**
   * 登记一个等待「移动后补弹」的玩家
   * <p>
   * 进服瞬间的弹窗被登录插件拦截时用：此时玩家还没登录（界面也会挡聊天栏，没法输入 /login），
   * 等完成登录后第一次真正移动再补弹。
   */
  public static void awaitMove(@Nullable Player player) {
    if (player == null || !unresolved(player) || entries().isEmpty()) {
      return;
    }
    AWAITING_MOVE.put(player.getUniqueId(), System.currentTimeMillis());
  }

  /**
   * 玩家移动时调用：若他正在等待补弹且已过冷却，就弹窗
   * <p>
   * 弹窗若再次被取消，{@link PolicyPage} 会重新登记，冷却避免未登录时每个移动包都撞一次打开事件。
   */
  public static void promptOnMove(Player player) {
    UUID id = player.getUniqueId();
    Long blockedAt = AWAITING_MOVE.get(id);
    if (blockedAt == null || System.currentTimeMillis() - blockedAt < RETRY_COOLDOWN_MS) {
      return;
    }
    AWAITING_MOVE.remove(id);
    prompt(player);
  }

  /** 玩家退出：清掉等待登记 */
  public static void forget(UUID playerId) {
    if (!AWAITING_MOVE.isEmpty()) {
      AWAITING_MOVE.remove(playerId);
    }
  }

  /** 在线、功能开启且尚未同意 */
  private static boolean unresolved(Player player) {
    return player.isOnline() && enabled() && !isAccepted(player.getUniqueId());
  }

  // ──────────────────────────────────────────────
  // 弹窗
  // ──────────────────────────────────────────────

  /**
   * 给尚未同意的玩家弹出协议界面
   * <p>
   * 由于法律要求，理论上任何其他页面都是我们提供的服务，因此在使用这些服务前必须先同意协议，使用 INSTANT 优先级保证弹窗在任何其他页面之上。
   * 已在栈中的同 key 页面会被 {@link PageArbiter} 去重，重复调用是安全的。
   */
  public static void prompt(@Nullable Player player) {
    if (player == null || !unresolved(player)) {
      return;
    }
    List<PolicyEntry> entries = entries();
    if (entries.isEmpty()) {
      return;
    }
    PageArbiter.get().open(player, new PolicyPage(entries, ui()), PagePriorityEnum.INSTANT);
  }

  // ──────────────────────────────────────────────
  // 解析工具
  // ──────────────────────────────────────────────

  private static PolicyUi.Button button(@Nullable SConfig conf, String path, Material defIcon,
      String defName, boolean defGlint) {
    Map<String, Object> map = conf == null ? Map.of() : conf.getSection(path);
    Material icon = material(map.get("icon"), defIcon, path + ".icon");
    List<String> lore = new ArrayList<>(lines(map.get("lore")));
    if (lore.isEmpty()) {
      lore.add(defName);
    }
    boolean glint = map.containsKey("enchantment_glint") ? bool(map.get("enchantment_glint")) : defGlint;
    return new PolicyUi.Button(icon, lore, glint);
  }

  @Nullable
  private static String text(@Nullable Object value) {
    if (value == null) {
      return null;
    }
    String raw = String.valueOf(value).trim();
    return raw.isEmpty() ? null : raw;
  }

  private static List<String> lines(@Nullable Object value) {
    if (value instanceof List<?> list) {
      List<String> out = new ArrayList<>(list.size());
      for (Object row : list) {
        if (row != null) {
          out.add(String.valueOf(row));
        }
      }
      return out;
    }
    String single = text(value);
    return single == null ? List.of() : List.of(single);
  }

  private static boolean bool(@Nullable Object value) {
    if (value instanceof Boolean b) {
      return b;
    }
    return value != null && Boolean.parseBoolean(String.valueOf(value).trim());
  }

  private static Material material(@Nullable Object value, Material fallback, String where) {
    String name = text(value);
    if (name == null) {
      return fallback;
    }
    Material found = Material.matchMaterial(name);
    if (found == null) {
      jlogger.warn("policyhelper %s 的材质 [%s] 无效，已改用 %s", where, name, fallback.name());
      return fallback;
    }
    return found;
  }

  /** 只接受带主机名的 http / https 链接，避免 {@code ClickEvent.openUrl} 收到怪东西 */
  private static boolean isWebUrl(String raw) {
    try {
      URI uri = new URI(raw);
      String scheme = uri.getScheme();
      if (scheme == null || uri.getHost() == null) {
        return false;
      }
      return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
    } catch (URISyntaxException e) {
      return false;
    }
  }
}
