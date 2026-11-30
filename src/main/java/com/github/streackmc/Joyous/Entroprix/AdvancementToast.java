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
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.StreackLib.utils.MCColor;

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
      advancement = register(key, reward);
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

  /** 运行时注册一条隐藏成就；失败则整体降级 */
  private static Advancement register(NamespacedKey key, Reward reward) {
    String icon = reward.iconMaterial().getKey().getKey();
    String title = MCColor.parse(EntroprixConf.kindColor(reward.kind()) + safeName(reward));
    String json = """
        {
          "criteria": {"trigger": {"trigger": "minecraft:impossible"}},
          "display": {
            "icon": {"id": "minecraft:%s"},
            "title": "%s",
            "description": "",
            "frame": "task",
            "background": "minecraft:textures/block/stone.png",
            "show_toast": true,
            "announce_to_chat": false,
            "hidden": true
          }
        }
        """.formatted(icon, escape(title));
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
}
