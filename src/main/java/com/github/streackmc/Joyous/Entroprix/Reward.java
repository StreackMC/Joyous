package com.github.streackmc.Joyous.Entroprix;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.Text;

/**
 * 一个奖励条目（v2 结构）
 * <p>
 * 一条奖励由两部分组成：<b>cmd</b>（抽中后立刻执行的指令）与 <b>item</b>（发给玩家的物品，
 * 可能经搜索弹窗揭晓）。旧存档里只有一个 {@code commands} 列表，读入时按「只有 cmd、没有 item」
 * 处理，因此老配置不需要任何迁移动作就能继续跑。
 * <p>
 * 另外两个可选字段：{@code icon}（弹窗里显示的图标，缺省用第一件物品的材质）、
 * {@code advancement}（本次奖励是否弹进度窗，缺省继承全局开关）。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class Reward {

  private String name = "";
  private int rate = 1;
  /** 0 = 普通、1 = 小保底、2 = 大保底 */
  private int guarantee;
  private final List<String> cmd = new ArrayList<>();
  private final List<RewardItem> items = new ArrayList<>();
  @Nullable
  private String icon;
  /** 三态：null = 继承全局，true = 弹，false = 不弹 */
  @Nullable
  private Boolean advancement;

  public Reward() {
  }

  public Reward(String name, int rate, int guarantee) {
    this.name = name;
    this.rate = rate;
    this.guarantee = guarantee;
  }

  // ──────────────────────────────────────────────
  // 读 / 写
  // ──────────────────────────────────────────────

  /**
   * 从配置里的一行解析
   * <p>
   * 兼容两种历史写法：{@code commands}（v1，仅指令）与 {@code cmd}（v2）。
   */
  public static Reward fromMap(Map<?, ?> map) {
    Reward reward = new Reward();
    Object rawName = map.get("name");
    reward.name = rawName == null ? "" : rawName.toString();

    Object rawRate = map.get("rate");
    reward.rate = rawRate instanceof Number n ? n.intValue() : 1;

    Object rawGuarantee = map.get("guarantee");
    reward.guarantee = rawGuarantee instanceof Number n ? n.intValue() : 0;

    Object rawCmd = map.get("cmd");
    if (rawCmd == null) {
      // v1：只有指令
      rawCmd = map.get("commands");
    }
    reward.cmd.addAll(readStrings(rawCmd));

    Object rawItem = map.get("item");
    if (rawItem == null) {
      rawItem = map.get("items");
    }
    if (rawItem instanceof List<?> list) {
      for (Object row : list) {
        RewardItem item = RewardItem.from(row);
        if (item != null) {
          reward.items.add(item);
        }
      }
    }

    Object rawIcon = map.get("icon");
    if (rawIcon != null && !rawIcon.toString().isBlank()) {
      reward.icon = rawIcon.toString().trim();
    }

    Object rawAdvancement = map.get("advancement");
    if (rawAdvancement instanceof Boolean bool) {
      reward.advancement = bool;
    } else if (rawAdvancement != null) {
      reward.advancement = Boolean.parseBoolean(rawAdvancement.toString().trim());
    }

    return reward;
  }

  /** 写回配置的一行（只写有意义的键，保持文件干净） */
  public Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("name", name);
    map.put("rate", rate);
    if (guarantee != 0) {
      map.put("guarantee", guarantee);
    }
    if (icon != null && !icon.isBlank()) {
      map.put("icon", icon);
    }
    if (advancement != null) {
      map.put("advancement", advancement);
    }
    if (!cmd.isEmpty()) {
      map.put("cmd", new ArrayList<>(cmd));
    }
    if (!items.isEmpty()) {
      List<Object> rows = new ArrayList<>(items.size());
      for (RewardItem item : items) {
        rows.add(item.toMap());
      }
      map.put("item", rows);
    }
    return map;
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

  /** 深拷贝（编辑页面的工作副本靠它做到「取消 = 真的没改」） */
  public Reward copy() {
    Reward copy = new Reward(name, rate, guarantee);
    copy.cmd.addAll(cmd);
    copy.items.addAll(items);
    copy.icon = icon;
    copy.advancement = advancement;
    return copy;
  }

  // ──────────────────────────────────────────────
  // 字段
  // ──────────────────────────────────────────────

  public String name() {
    return name;
  }

  public void name(String name) {
    this.name = name == null ? "" : name;
  }

  public int rate() {
    return rate;
  }

  public void rate(int rate) {
    this.rate = Math.max(0, rate);
  }

  public int guarantee() {
    return guarantee;
  }

  public void guarantee(int guarantee) {
    this.guarantee = Math.max(0, Math.min(2, guarantee));
  }

  public RewardKind kind() {
    return RewardKind.of(guarantee);
  }

  public List<String> cmd() {
    return cmd;
  }

  public List<RewardItem> items() {
    return items;
  }

  @Nullable
  public String icon() {
    return icon;
  }

  public void icon(@Nullable String icon) {
    this.icon = (icon == null || icon.isBlank()) ? null : icon.trim();
  }

  /** 三态：null = 继承全局 */
  @Nullable
  public Boolean advancement() {
    return advancement;
  }

  public void advancement(@Nullable Boolean advancement) {
    this.advancement = advancement;
  }

  /** 这次奖励要不要弹进度窗（自身设置优先，其次全局） */
  public boolean showAdvancement() {
    return advancement != null ? advancement : EntroprixConf.advancement();
  }

  // ──────────────────────────────────────────────
  // 展示
  // ──────────────────────────────────────────────

  /**
   * 弹窗里显示这件奖励用的图标
   * <p>
   * 优先级：配置的 {@code icon} → 第一件物品的材质 → 箱子。
   */
  public Material iconMaterial() {
    if (icon != null && !icon.isBlank()) {
      Material material = Material.matchMaterial(icon.trim().toLowerCase(Locale.ROOT));
      if (material == null) {
        material = Material.matchMaterial("minecraft:" + icon.trim().toLowerCase(Locale.ROOT));
      }
      if (material != null && material.isItem()) {
        return material;
      }
    }
    if (!items.isEmpty()) {
      Material material = items.get(0).material();
      if (material != Material.AIR) {
        return material;
      }
    }
    return Material.CHEST;
  }

  /**
   * 图标上的 Lore
   * <p>
   * 有物品时：第一行「含有 X 个奖励：」，后面每行一件物品的名字；
   * 只有指令、没有物品时：一行空字符串。首行文案走 i18n，物品名保持配置原样
   * （颜色码与 PAPI 由渲染方统一解析）。
   */
  public List<String> lore() {
    List<String> lore = new ArrayList<>();
    if (items.isEmpty()) {
      lore.add("");
      return lore;
    }
    lore.add(i18n.tr("entroprix.gui.reward_lore", items.size()));
    for (RewardItem item : items) {
      lore.add(item.displayName());
    }
    return lore;
  }

  /** 弹窗里真正摆出来的那件图标物品（标题与 Lore 不解析 PAPI） */
  public ItemStack displayItem() {
    return displayItem(null);
  }

  /**
   * 弹窗里真正摆出来的那件图标物品
   * <p>
   * 名字与 Lore 都在这里统一过 {@link Text#component(Player, String)}：{@code &} 颜色码、
   * PAPI 占位符一次解析完，不会再出现「配置里写了颜色但界面上是字面量」。
   *
   * @param viewer 解析 PAPI 用，可为 null
   */
  public ItemStack displayItem(@Nullable Player viewer) {
    ItemStack stack = new ItemStack(iconMaterial());
    ItemMeta meta = stack.getItemMeta();
    if (meta != null) {
      String label = name.isBlank() ? "&f" + iconMaterial().getKey().getKey() : name;
      meta.displayName(Text.component(viewer, label));
      meta.lore(lore().stream().map(line -> Text.component(viewer, line)).toList());
      stack.setItemMeta(meta);
    }
    return stack;
  }

  /** 把本奖励的所有物品克隆一份出来（发放用；不解析 PAPI） */
  public List<ItemStack> createItems() {
    return createItems(null);
  }

  /**
   * 把本奖励的所有物品克隆一份出来（发放用）
   *
   * @param viewer 解析物品显示名里的 PAPI 用，可为 null
   */
  public List<ItemStack> createItems(@Nullable Player viewer) {
    if (items.isEmpty()) {
      return Collections.emptyList();
    }
    List<ItemStack> out = new ArrayList<>(items.size());
    for (RewardItem item : items) {
      out.add(item.create(viewer));
    }
    return out;
  }

  @Override
  public String toString() {
    return name + "(" + rate + ",g" + guarantee + ",cmd" + cmd.size() + ",item" + items.size() + ")";
  }
}
