package com.github.streackmc.Joyous.Entroprix;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.utils.interact.Text;
import com.github.streackmc.Joyous.utils.jlogger;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 进度（advancement）弹窗
 * <p>
 * 服务端没有「发一个 toast」的接口，能做这件事的只有 <b>真的授予一个成就</b>。
 * 于是这里为每条奖励注册一个 {@code hidden + announce_to_chat=false} 的一次性成就：
 * 授予 → 客户端弹 toast → 一秒后收回，下次还能再弹。
 * <p>
 * 注册失败（服务端拒绝运行时加载成就）只记一次警告并整体降级为「不弹窗」，
 * 不影响抽卡本身——这是刻意的：进度窗是锦上添花，不该把主流程拖下水。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class AdvancementToast {

  /** 触发条件固定用 {@code minecraft:impossible}，我们自己授予它 */
  private static final String CRITERIA = "trigger";

  /** 已经失败过的键（避免每条奖励每次都刷一遍日志） */
  private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

  private static volatile boolean unavailable;

  private AdvancementToast() {
  }

  /**
   * 弹一次进度窗
   *
   * @param player   目标玩家
   * @param reward   奖励（提供名字与图标）
   * @param identity 稳定标识（一般用「池名#序号」）；同一标识对应同一个成就
   */
  public static void show(Player player, Reward reward, String identity) {
    if (unavailable || player == null || reward == null || !reward.showAdvancement()) {
      return;
    }
    NamespacedKey key = keyOf(identity);
    if (FAILED.contains(key.asString())) {
      return;
    }
    Advancement advancement = Bukkit.getAdvancement(key);
    if (advancement == null) {
      advancement = register(key, reward, player);
    }
    if (advancement == null) {
      return;
    }
    final Advancement target = advancement;
    Runnable award = () -> award(player, target);
    if (Bukkit.isPrimaryThread()) {
      award.run();
    } else {
      Bukkit.getScheduler().runTask(Joyous.plugin, award);
    }
  }

  private static void award(Player player, Advancement advancement) {
    try {
      AdvancementProgress progress = player.getAdvancementProgress(advancement);
      // 先收回：这样同一条奖励第二次抽到时还能再弹
      for (String criteria : progress.getAwardedCriteria()) {
        progress.revokeCriteria(criteria);
      }
      if (!progress.awardCriteria(CRITERIA)) {
        return;
      }
      // 一秒后收回，避免在成就界面里留下永久「已完成」
      Bukkit.getScheduler().runTaskLater(Joyous.plugin, () -> {
        if (!player.isOnline()) {
          return;
        }
        AdvancementProgress later = player.getAdvancementProgress(advancement);
        for (String criteria : later.getAwardedCriteria()) {
          later.revokeCriteria(criteria);
        }
      }, 20L);
    } catch (Exception e) {
      jlogger.warn("Entroprix 无法弹出进度窗：%s", e.getLocalizedMessage(), e);
    }
  }

  private static NamespacedKey keyOf(String identity) {
    String seed = identity == null ? "reward" : identity;
    return new NamespacedKey(Joyous.plugin,
        "reward_" + Integer.toHexString(seed.hashCode()).toLowerCase(Locale.ROOT));
  }

  /**
   * 运行时注册一条隐藏成就；失败则整体降级
   * <p>
   * 标题是<b>文本组件</b>而不是字符串：成就的 {@code display.title} 按组件解析，
   * 直接把带 {@code §} 的字符串塞进去只会原样显示颜色码。这里先把奖励名解析成纯文本
   * （PAPI + 颜色码都过一遍），再用档位颜色拼成 {@code {"text":…,"color":…}}。
   */
  private static Advancement register(NamespacedKey key, Reward reward, Player player) {
    String icon = reward.iconMaterial().getKey().getKey();
    String plain = PlainTextComponentSerializer.plainText()
        .serialize(Text.component(player, safeName(reward)));
    String color = jsonColor(EntroprixConf.kindColor(reward.kind()));
    String json = """
        {
          "criteria": {"trigger": {"trigger": "minecraft:impossible"}},
          "display": {
            "icon": {"id": "minecraft:%s"},
            "title": {"text": "%s", "color": "%s"},
            "description": {"text": ""},
            "frame": "task",
            "background": "minecraft:textures/block/stone.png",
            "show_toast": true,
            "announce_to_chat": false,
            "hidden": true
          }
        }
        """.formatted(icon, escape(plain), color);
    try {
      Advancement advancement = Bukkit.getUnsafe().loadAdvancement(key, json);
      if (advancement == null) {
        FAILED.add(key.asString());
      }
      return advancement;
    } catch (Throwable t) {
      FAILED.add(key.asString());
      if (!unavailable) {
        unavailable = true;
        jlogger.warn("Entroprix 无法注册进度弹窗（服务端拒绝运行时加载成就），已整体关闭该功能：%s",
            t.getLocalizedMessage(), t);
      }
      return null;
    }
  }

  private static String safeName(Reward reward) {
    String name = reward.name();
    if (name == null || name.isBlank()) {
      return reward.iconMaterial().getKey().getKey();
    }
    return name;
  }

  private static String escape(String text) {
    return text.replace("\\", "\\\\").replace("\"", "\\\"");
  }

  /**
   * 原版遗留颜色码 → 成就 JSON 里的颜色名
   * <p>
   * {@code display.title} 是组件而不是字符串，颜色必须写成组件字段；认不出来的码按白色处理。
   */
  private static String jsonColor(String legacy) {
    char code = 'f';
    if (legacy != null) {
      for (int i = 0; i + 1 < legacy.length(); i++) {
        char c = legacy.charAt(i);
        if (c == '&' || c == '\u00a7') {
          code = Character.toLowerCase(legacy.charAt(i + 1));
        }
      }
    }
    return switch (code) {
      case '0' -> "black";
      case '1' -> "dark_blue";
      case '2' -> "dark_green";
      case '3' -> "dark_aqua";
      case '4' -> "dark_red";
      case '5' -> "dark_purple";
      case '6' -> "gold";
      case '7' -> "gray";
      case '8' -> "dark_gray";
      case '9' -> "blue";
      case 'a' -> "green";
      case 'b' -> "aqua";
      case 'c' -> "red";
      case 'd' -> "light_purple";
      case 'e' -> "yellow";
      default -> "white";
    };
  }
}
