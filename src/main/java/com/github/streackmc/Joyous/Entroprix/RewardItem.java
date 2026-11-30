package com.github.streackmc.Joyous.Entroprix;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.github.streackmc.Joyous.utils.jlogger;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 奖励里的一件物品
 * <p>
 * v2 的奖励被拆成「指令」与「物品」两部分，这里是物品部分的最小描述：
 * <b>材质 id + 数量 + 显示名</b>。刻意不保存完整的 {@link ItemStack}——
 * 配置文件要能被人读懂、能手改，把 NBT 塞进 yml 会让它彻底失去可读性。
 * <p>
 * 三种配置写法都认（见 {@link #from(Object)}）：
 * <pre>
 * item:
 *   - id: diamond        # 完整写法
 *     amount: 3
 *     name: "&b钻石"
 *   - "diamond 3"        # 简写：id + 数量
 *   - "diamond"          # 只有 id，数量按 1
 * </pre>
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RewardItem {

  private final String id;
  private final int amount;
  @Nullable
  private final String name;

  public RewardItem(String id, int amount, @Nullable String name) {
    String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    // 与 id() 的约定一致：对外只暴露不带命名空间的材质名，
    // 否则没配 name 的物品在 lore 里会显示成 "minecraft:emerald"
    if (normalized.startsWith("minecraft:")) {
      normalized = normalized.substring("minecraft:".length());
    }
    this.id = normalized;
    this.amount = Math.max(1, amount);
    this.name = (name == null || name.isBlank()) ? null : name;
  }

  /** 从一件真实物品登记一条（编辑器用：取材质、堆叠数与自定义显示名） */
  public static RewardItem of(ItemStack stack) {
    String id = stack.getType().getKey().getKey();
    String display = null;
    ItemMeta meta = stack.getItemMeta();
    if (meta != null && meta.hasDisplayName()) {
      var component = meta.displayName();
      if (component != null) {
        String plain = PlainTextComponentSerializer.plainText().serialize(component);
        if (!plain.isBlank()) {
          display = plain;
        }
      }
    }
    return new RewardItem(id, Math.max(1, stack.getAmount()), display);
  }

  /**
   * 解析一行配置
   *
   * @param raw Map（id/amount/name）或字符串（{@code "id"} / {@code "id 数量"}）
   * @return 解析结果；无法解析返回 null
   */
  @Nullable
  public static RewardItem from(@Nullable Object raw) {
    if (raw == null) {
      return null;
    }
    if (raw instanceof Map<?, ?> map) {
      Object id = map.get("id");
      if (id == null) {
        id = map.get("material");
      }
      if (id == null) {
        return null;
      }
      int amount = 1;
      Object rawAmount = map.get("amount");
      if (rawAmount instanceof Number number) {
        amount = number.intValue();
      } else if (rawAmount != null) {
        try {
          amount = Integer.parseInt(rawAmount.toString().trim());
        } catch (NumberFormatException ignored) {
          amount = 1;
        }
      }
      Object nameObj = map.get("name");
      return new RewardItem(id.toString(), amount, nameObj == null ? null : nameObj.toString());
    }
    String text = raw.toString().trim();
    if (text.isEmpty()) {
      return null;
    }
    String[] parts = text.split("\\s+");
    int amount = 1;
    if (parts.length >= 2) {
      try {
        amount = Integer.parseInt(parts[1]);
      } catch (NumberFormatException ignored) {
        amount = 1;
      }
    }
    return new RewardItem(parts[0], amount, null);
  }

  /** 材质 id（{@code minecraft:} 前缀已剥除，全小写） */
  public String id() {
    return id;
  }

  public int amount() {
    return amount;
  }

  /** 配置里写的显示名；没写返回 null */
  @Nullable
  public String name() {
    return name;
  }

  /** 解析材质；无法解析返回 {@link Material#AIR} */
  public Material material() {
    if (id.isEmpty()) {
      return Material.AIR;
    }
    Material material = Material.matchMaterial(id);
    if (material == null) {
      material = Material.matchMaterial("minecraft:" + id);
    }
    return material == null ? Material.AIR : material;
  }

  /** Lore 里使用的名字：优先配置的 name，否则退回材质 id */
  public String displayName() {
    return name != null ? name : id;
  }

  /** 造一件真实物品（数量按配置，名字按配置） */
  public ItemStack create() {
    Material material = material();
    if (material == Material.AIR) {
      jlogger.warn("Entroprix 奖励物品 [%s] 不是合法材质，已跳过", id);
      material = Material.STONE;
    }
    ItemStack stack = new ItemStack(material, amount);
    if (name != null) {
      ItemMeta meta = stack.getItemMeta();
      if (meta != null) {
        meta.displayName(com.github.streackmc.Joyous.utils.interact.chestui.Canvas.legacy(name));
        stack.setItemMeta(meta);
      }
    }
    return stack;
  }

  /** 写回配置用的一行 */
  public Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", id);
    if (amount != 1) {
      map.put("amount", amount);
    }
    if (name != null) {
      map.put("name", name);
    }
    return map;
  }

  @Override
  public String toString() {
    return id + " x" + amount;
  }
}
