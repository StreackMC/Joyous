package com.github.streackmc.Joyous.JRedeem.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.Entroprix.RewardItem;

/**
 * 一个兑换码的奖励内容
 * <p>
 * 结构刻意与 Entroprix v2 的奖励完全一致——{@code cmd}（指令）与 {@code item}（物品）
 * 两部分，因此两边配置文件里的奖励可以互相照抄。物品条目直接复用
 * {@link RewardItem}（{@code id} / {@code amount} / {@code name}，也支持
 * {@code "diamond 3"} 简写），保证材质解析、数量、显示名这三件事只有一套实现。
 * <p>
 * 与 Entroprix 的唯一区别：这里没有 {@code advancement} / {@code icon} / {@code kind}——
 * 兑换码不做展示，奖励直接进背包，也就不需要图标和进度弹窗。
 * <p>
 * 读取时兼容早期草稿里的复数键名（{@code cmds} / {@code items}）。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RedeemReward {

  private final List<String> cmd = new ArrayList<>();
  private final List<RewardItem> item = new ArrayList<>();

  public RedeemReward() {
  }

  /**
   * 从 JSON 里的一段 rewards 解析
   *
   * @param map {@code {"cmd": [...], "item": [...]}}，允许用旧的 {@code cmds}/{@code items}
   */
  public static RedeemReward fromMap(@Nullable Map<?, ?> map) {
    RedeemReward reward = new RedeemReward();
    if (map == null) {
      return reward;
    }
    Object rawCmd = map.containsKey("cmd") ? map.get("cmd") : map.get("cmds");
    reward.cmd.addAll(readStrings(rawCmd));

    Object rawItem = map.containsKey("item") ? map.get("item") : map.get("items");
    if (rawItem instanceof List<?> list) {
      for (Object row : list) {
        RewardItem parsed = RewardItem.from(row);
        if (parsed != null) {
          reward.item.add(parsed);
        }
      }
    }
    return reward;
  }

  public static RedeemReward of(List<String> cmd, List<RewardItem> items) {
    RedeemReward reward = new RedeemReward();
    if (cmd != null) {
      reward.cmd.addAll(cmd);
    }
    if (items != null) {
      reward.item.addAll(items);
    }
    return reward;
  }

  /** 写回 JSON 用；键名与 Entroprix 一致（单数） */
  public Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("cmd", new ArrayList<>(cmd));
    List<Object> rows = new ArrayList<>(item.size());
    for (RewardItem one : item) {
      rows.add(one.toMap());
    }
    map.put("item", rows);
    return map;
  }

  public List<String> cmd() {
    return cmd;
  }

  public List<RewardItem> item() {
    return item;
  }

  /** 既没有指令也没有物品——这种兑换码兑了等于没兑 */
  public boolean empty() {
    return cmd.isEmpty() && item.isEmpty();
  }

  public boolean addCommand(String command) {
    if (command == null || command.isBlank()) {
      return false;
    }
    cmd.add(command.trim());
    return true;
  }

  public boolean addItem(RewardItem one) {
    if (one == null) {
      return false;
    }
    item.add(one);
    return true;
  }

  /** 造一份真实的物品列表（发放用；不解析 PAPI） */
  public List<ItemStack> createItems() {
    return createItems(null);
  }

  /**
   * 造一份真实的物品列表（发放用）
   *
   * @param viewer 解析物品显示名里的 PAPI 用，可为 null
   */
  public List<ItemStack> createItems(@Nullable org.bukkit.entity.Player viewer) {
    List<ItemStack> out = new ArrayList<>(item.size());
    for (RewardItem one : item) {
      out.add(one.create(viewer));
    }
    return out;
  }

  private static List<String> readStrings(@Nullable Object raw) {
    List<String> out = new ArrayList<>();
    if (raw instanceof List<?> list) {
      for (Object row : list) {
        if (row != null && !row.toString().isBlank()) {
          out.add(row.toString());
        }
      }
    } else if (raw != null && !raw.toString().isBlank()) {
      out.add(raw.toString());
    }
    return out;
  }

  @Override
  public String toString() {
    return "cmd" + cmd.size() + ",item" + item.size();
  }
}
