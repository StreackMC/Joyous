package com.github.streackmc.Joyous.Entroprix;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.Joyous.utils.interact.DetachReasonEnum;
import com.github.streackmc.Joyous.utils.interact.PageArbiter;
import com.github.streackmc.Joyous.utils.interact.PagePriorityEnum;

/**
 * 搜索式弹窗的入口与收尾
 * <p>
 * 设计上只有一条硬规则：<b>界面一旦打开，这批物品就算发出去了</b>。
 * 所以打开前先把物品写进 {@link PendingRewards}，任何形式的结束（关界面、被别的界面顶掉、
 * 断线、关服、崩溃）都以「已领取」结算，玩家该拿到的一个都不会少。
 * <p>
 * 打开优先度：正式结果固定为 {@link PagePriorityEnum#INSERT}——不打断玩家手上的界面，
 * 等当前这一页结束再轮到抽卡结果；编辑器里的预览才用 {@code INSTANT}。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RewardSearchController {

  private RewardSearchController() {
  }

  /** 打开一个正式的结果弹窗（会写待发放存档、关闭时发放） */
  public static void open(Player player, List<Reward> rewards) {
    open(player, rewards, false);
  }

  /**
   * 打开结果弹窗
   *
   * @param preview true 时只展示不发放、不写存档（编辑界面的预览）
   */
  public static void open(Player player, List<Reward> rewards, boolean preview) {
    if (player == null || rewards == null || rewards.isEmpty()) {
      return;
    }
    // 先定下展示顺序：后面写存档、展示、结算都按同一个列表来，避免顺序对不上
    List<Reward> ordered = ordered(rewards);
    String sessionId = UUID.randomUUID().toString().substring(0, 8);
    if (!preview) {
      List<ItemStack> items = flatten(ordered, player);
      if (items.isEmpty()) {
        // 全是纯指令奖励：没有东西可展示，直接跑完
        return;
      }
      PendingRewards.put(player.getUniqueId(), sessionId, items);
    }
    PageArbiter.get().open(player, new RewardSearchPage(ordered, preview, sessionId),
        PagePriorityEnum.INSTANT);
  }

  /**
   * 按 {@code display.chestui.auto-sort} 决定展示顺序
   * <p>
   * 开启时按档位从高到低排（大保底 → 小保底 → 普通），同档位保留抽出的先后顺序；
   * 关闭时原样返回。排序只动展示顺序，发放内容与数量都不变。
   */
  private static List<Reward> ordered(List<Reward> rewards) {
    if (!EntroprixConf.autoSort() || rewards.size() < 2) {
      return rewards;
    }
    List<Reward> sorted = new ArrayList<>(rewards);
    sorted.sort(Comparator.comparingInt((Reward reward) -> reward.kind().ordinal()).reversed());
    return sorted;
  }

  /**
   * 弹窗结束时的结算
   * <p>
   * 断线与关服<b>不在这里发放</b>：那一刻玩家背包可能来不及存盘，
   * 立刻塞进去反而会丢。让记录留着，下次上线由 {@link PendingRewards#deliver(Player)} 补发。
   */
  static void finish(@Nullable Player player, List<Reward> rewards, boolean preview,
      DetachReasonEnum why, String sessionId) {
    if (preview) {
      return;
    }
    if (why == DetachReasonEnum.QUIT || why == DetachReasonEnum.SHUTDOWN) {
      jlogger.debug("Entroprix 结果弹窗因 %s 中断，%s 条奖励留在待发放存档", why,
          rewards.size());
      return;
    }
    if (player == null) {
      return;
    }
    // 先删记录再给物品：宁可极小概率丢一次，也不要「发了但记录还在」导致下次重复发放
    List<ItemStack> items = PendingRewards.take(player.getUniqueId(), sessionId);
    if (items.isEmpty()) {
      items = flatten(rewards, player);
    }
    give(player, items);
  }

  /** 不走弹窗，直接把物品发下去（{@code display.chestui.enabled: false} 时走这条） */
  public static void grantNow(Player player, List<Reward> rewards) {
    if (player == null || rewards == null || rewards.isEmpty()) {
      return;
    }
    give(player, flatten(rewards, player));
  }

  /** 把所有奖励的物品摊平成一个列表 */
  static List<ItemStack> flatten(List<Reward> rewards) {
    return flatten(rewards, null);
  }

  /**
   * 把所有奖励的物品摊平成一个列表
   *
   * @param viewer 解析物品显示名里的 PAPI 用，可为 null
   */
  static List<ItemStack> flatten(List<Reward> rewards, @Nullable Player viewer) {
    List<ItemStack> items = new ArrayList<>();
    for (Reward reward : rewards) {
      items.addAll(reward.createItems(viewer));
    }
    return items;
  }

  /** 给物品；背包塞不下的掉在脚下 */
  private static void give(Player player, List<ItemStack> items) {
    if (items.isEmpty()) {
      return;
    }
    int count = 0;
    for (ItemStack item : items) {
      if (item == null || item.getType().isAir()) {
        continue;
      }
      count += item.getAmount();
      for (ItemStack rest : player.getInventory().addItem(item).values()) {
        player.getWorld().dropItemNaturally(player.getLocation(), rest);
      }
    }
    // player.sendMessage(i18n.tr("entroprix.gui.claimed", count));
  }
}
