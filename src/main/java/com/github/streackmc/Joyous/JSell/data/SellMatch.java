package com.github.streackmc.Joyous.JSell.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;

/**
 * 可售物品的匹配模式
 * <p>
 * 管理员登记一条可售物品时，登记的是<b>一个模板</b>；玩家放进来的是「实例」。二者怎么算同一个物品，
 * 由这里决定：
 * <ul>
 *   <li>{@link #STRICT} —— 严格相等：类型与<b>全部</b>物品数据都必须一致，只是不比较堆叠数量。
 *       语义等同于 {@link ItemStack#isSimilar(ItemStack)}。</li>
 *   <li>{@link #CONTAINS} —— 至少包含：类型必须相同，且<b>模板上有的东西实例上也必须有</b>；
 *       实例多出来的部分不影响匹配。</li>
 * </ul>
 * 两种模式都<b>不比较堆叠数量</b>——数量只影响价值，不影响「是不是这个物品」。
 *
 * <h3>为什么不用 {@code ItemStack#serialize()}</h3>
 * 那是「存档用」的序列化结果，它的结构随版本变（1.21.5 起从 {@code type/meta} 变成了
 * {@code id/components}），拿它做子集比较等于把匹配逻辑绑在某个版本的存档格式上。
 * 这里改成两部分：
 * <ol>
 *   <li>「可叠加」的几项用手写规则：PDC 子集、Lore 前缀、附魔等级 ≥ 模板、自定义名一致；</li>
 *   <li>其余<b>所有</b>数据组件（属性、无法破坏、模型、药水、旗帜图案……）逐项比对——
 *       模板上有就必须一致，实例多出来的组件不管。这样新版本加了新组件也自动被覆盖，
 *       不需要我们跟着改代码。</li>
 * </ol>
 *
 * @author kdxiaoyi
 * @since 0.3.0
 */
public enum SellMatch {

  /** 严格相等（忽略数量） */
  STRICT("strict"),
  /** 至少包含传入物品的 NBT */
  CONTAINS("contains");

  private final String id;

  SellMatch(String id) {
    this.id = id;
  }

  /** 配置/存档里用的名字 */
  public String id() {
    return id;
  }

  /** 解析名字；不认识时回落到 {@link #STRICT} */
  public static SellMatch parse(@Nullable String raw) {
    String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    for (SellMatch mode : values()) {
      if (mode.id.equals(value)) {
        return mode;
      }
    }
    return STRICT;
  }

  /** 全部名字（给聊天栏提示用） */
  public static List<String> ids() {
    List<String> list = new ArrayList<>(values().length);
    for (SellMatch mode : values()) {
      list.add(mode.id);
    }
    return list;
  }

  /** 下一个模式（详情界面里点击切换） */
  public SellMatch next() {
    SellMatch[] all = values();
    return all[(ordinal() + 1) % all.length];
  }

  /**
   * 判断实例是否命中模板
   *
   * @param item     玩家放进来/要出售的物品
   * @param template 管理员登记的模板
   * @return 是否为同一个物品
   */
  public boolean matches(@Nullable ItemStack item, @Nullable ItemStack template) {
    if (item == null || template == null) {
      return false;
    }
    if (item.getType().isAir() || template.getType().isAir()) {
      return false;
    }
    if (item.getType() != template.getType()) {
      return false;
    }
    if (this == STRICT) {
      // isSimilar 比较类型 + 物品数据，但**忽略堆叠数量**，正是「严格相等」想要的语义
      return item.isSimilar(template);
    }
    return contains(item, template);
  }

  /** 差异不可比（不匹配）时的返回值 */
  public static final int NO_MATCH = Integer.MAX_VALUE;

  /**
   * 实例与模板之间的「可收购 NBT 差异」代价
   * <p>
   * 同一材质下可能登记了多条模板（白板剑、带附魔的剑、带自定义名的剑……），玩家手里那把剑
   * 往往同时命中好几条。挑哪一条，判据是<b>差异最小</b>：
   * <ul>
   *   <li>{@code 0} —— NBT 完全相同（{@code isSimilar} 成立），这是最优先的情况；</li>
   *   <li>数值越小越"贴近"模板，价格与限额也就越符合管理员的本意。</li>
   * </ul>
   * 代价的构成刻意保持简单、可解释：<b>多出来的数据组件</b>（每个 1）、
   * <b>多出来的 Lore 行</b>、<b>高出的附魔等级</b>、<b>多出来的 PDC 键</b>。
   * 它只用来排序，不参与「能不能卖」的判断——那是 {@link #matches} 的事。
   *
   * @return 代价值；不匹配返回 {@link #NO_MATCH}
   */
  public int difference(@Nullable ItemStack item, @Nullable ItemStack template) {
    if (!matches(item, template)) {
      return NO_MATCH;
    }
    if (item == null || template == null || item.isSimilar(template)) {
      return 0;
    }
    int cost = 0;

    // ① 实例上多出来的数据组件
    for (DataComponentType type : item.getDataTypes()) {
      if (isDurabilityWear(type)) {
        // 用旧了不算「多出来的数据」：否则半损的剑总比满耐久的模板贵 1 点代价，
        // 同样的东西会因为磨损程度被排到别的条目上去
        continue;
      }
      if (!template.hasData(type)) {
        cost++;
      }
    }

    // ② 多出来的 Lore 行
    ItemMeta actualMeta = item.getItemMeta();
    ItemMeta requiredMeta = template.getItemMeta();
    int actualLore = actualMeta == null || actualMeta.lore() == null ? 0 : actualMeta.lore().size();
    int requiredLore = requiredMeta == null || requiredMeta.lore() == null
        ? 0 : requiredMeta.lore().size();
    if (actualLore > requiredLore) {
      cost += actualLore - requiredLore;
    }

    // ③ 高出的附魔等级
    if (requiredMeta != null && actualMeta != null) {
      for (Map.Entry<Enchantment, Integer> enchant : requiredMeta.getEnchants().entrySet()) {
        int delta = actualMeta.getEnchantLevel(enchant.getKey()) - enchant.getValue();
        if (delta > 0) {
          cost += delta;
        }
      }

      // ④ 实例上多出来的 PDC 键
      PersistentDataContainer actualPdc = actualMeta.getPersistentDataContainer();
      PersistentDataContainer requiredPdc = requiredMeta.getPersistentDataContainer();
      for (org.bukkit.NamespacedKey key : actualPdc.getKeys()) {
        if (!requiredPdc.has(key)) {
          cost++;
        }
      }
    }
    return cost;
  }

  /** 「至少包含」的判定：模板上出现的每一处物品数据都必须在实例上成立 */
  private static boolean contains(ItemStack item, ItemStack template) {    ItemMeta required = template.getItemMeta();
    ItemMeta actual = item.getItemMeta();
    if (required == null) {
      // 模板没有 meta，实例有 meta 也算命中（「多出来」的部分不管）
      return true;
    }
    if (actual == null) {
      actual = new ItemStack(item.getType()).getItemMeta();
      if (actual == null) {
        return true;
      }
    }

    // ① 自定义名
    if (required.hasDisplayName() && !Objects.equals(required.displayName(), actual.displayName())) {
      return false;
    }

    // ② Lore：模板必须是指定行数的前缀（「物品说明里前几行一致」）
    List<net.kyori.adventure.text.Component> requiredLore = required.lore();
    if (requiredLore != null && !requiredLore.isEmpty()) {
      List<net.kyori.adventure.text.Component> actualLore = actual.lore();
      if (actualLore == null || actualLore.size() < requiredLore.size()) {
        return false;
      }
      for (int i = 0; i < requiredLore.size(); i++) {
        if (!Objects.equals(requiredLore.get(i), actualLore.get(i))) {
          return false;
        }
      }
    }

    // ③ 附魔：模板的每一项都要在实例上存在，且等级不低于模板
    for (Map.Entry<Enchantment, Integer> enchant : required.getEnchants().entrySet()) {
      if (actual.getEnchantLevel(enchant.getKey()) < enchant.getValue()) {
        return false;
      }
    }
    // ③b 附魔书：存起来的附魔走的是另一套 getter
    if (required instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta requiredBook) {
      for (Map.Entry<Enchantment, Integer> enchant : requiredBook.getStoredEnchants().entrySet()) {
        int level = (actual instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta actualBook)
            ? actualBook.getStoredEnchantLevel(enchant.getKey())
            : 0;
        if (level < enchant.getValue()) {
          return false;
        }
      }
    }

    // ④ PDC：模板的每个键都要在实例上有同名同值的项（实例可以多）
    PersistentDataContainer requiredPdc = required.getPersistentDataContainer();
    PersistentDataContainer actualPdc = actual.getPersistentDataContainer();
    for (org.bukkit.NamespacedKey key : requiredPdc.getKeys()) {
      if (!pdcValueEquals(requiredPdc, actualPdc, key)) {
        return false;
      }
    }

    // ⑤ 其余数据组件逐项比对（上面处理过的几项跳过）
    for (DataComponentType type : template.getDataTypes()) {
      if (handledSeparately(type)) {
        continue;
      }
      if (!(type instanceof DataComponentType.Valued<?> valued)) {
        // 无值组件（如「无法破坏」的开关位）：只要求「有没有」一致
        if (item.hasData(type) != template.hasData(type)) {
          return false;
        }
        continue;
      }
      Object wanted = template.getData(cast(valued));
      Object found = item.getData(cast(valued));
      if (!Objects.equals(wanted, found)) {
        return false;
      }
    }
    return true;
  }

  /**
   * 已经在手写规则里处理过的组件
   * <p>
   * 有常量的（{@code damage}）直接比常量，没有常量的只能按键名判断——
   * 1.21.8 的 {@code DataComponentTypes} 并未暴露 {@code CUSTOM_DATA}，
   * 但组件本身一定会出现在 {@code getDataTypes()} 里。
   */
  private static boolean handledSeparately(DataComponentType type) {
    if (isDurabilityWear(type)) {
      return true;
    }
    String key = type.getKey().getKey();
    return switch (key) {
      case "custom_data", "custom_name", "lore", "enchantments", "stored_enchantments" -> true;
      default -> false;
    };
  }

  /**
   * 「用旧了」留下的痕迹
   * <p>
   * {@code minecraft:damage} 是已损耗的耐久，不代表物品身份：崭新的一把钻石剑和用了一半的
   * 是<b>同一种</b>物品。模板登记时若带了非零损耗，逐组件比对就会要求实例的损耗值一字不差，
   * 结果是「同一把剑换个人拿就卖不掉」，而开了耐久折损的条目反而永远收不到东西。
   * <p>
   * {@code max_damage} 与 {@code unbreakable} 不算痕迹——那是物品本身的属性，
   * 数据包可以把它们改掉，改了就是另一种东西。
   * <p>
   * 这里按<b>组件键</b>比对而不是名字符串：{@code DAMAGE} 常量在 1.21.8 是存在的，
   * 用它比自己写 {@code "damage"} 更不容易被写错或改名坑到。
   */
  private static boolean isDurabilityWear(DataComponentType type) {
    return DataComponentTypes.DAMAGE.getKey().equals(type.getKey());
  }

  @SuppressWarnings("unchecked")
  private static DataComponentType.Valued<Object> cast(DataComponentType.Valued<?> type) {
    return (DataComponentType.Valued<Object>) type;
  }

  /**
   * 单个 PDC 键的值是否相等
   * <p>
   * Bukkit 没有提供「读出这个键是什么类型」的方法（{@code getType} 并不在 API 里），
   * 所以按<b>常见类型逐个试</b>：先用模板侧能读出来的那个类型作为判据，再拿同一类型去读实例侧。
   * 都不匹配时退化成「实例上只要有这个键就算命中」——嵌套容器就属于这种情况。
   */
  private static boolean pdcValueEquals(PersistentDataContainer required,
      PersistentDataContainer actual, org.bukkit.NamespacedKey key) {
    if (!actual.has(key)) {
      return false;
    }
    for (PersistentDataType<?, ?> type : PDC_TYPES) {
      if (!required.has(key, castType(type))) {
        continue;
      }
      Object wanted = required.get(key, castType(type));
      Object found = actual.get(key, castType(type));
      return Objects.equals(wanted, found);
    }
    if (required.has(key, PersistentDataType.TAG_CONTAINER)) {
      PersistentDataContainer a = actual.get(key, PersistentDataType.TAG_CONTAINER);
      PersistentDataContainer b = required.get(key, PersistentDataType.TAG_CONTAINER);
      if (a == null || b == null) {
        return false;
      }
      try {
        return java.util.Arrays.equals(b.serializeToBytes(), a.serializeToBytes());
      } catch (Exception e) {
        return false;
      }
    }
    // 未知类型：键存在即视为命中（宁宽也不把合法物品判成不可售）
    return true;
  }

  /** 会被逐个尝试的标量类型 */
  private static final java.util.List<PersistentDataType<?, ?>> PDC_TYPES = java.util.List.of(
      PersistentDataType.STRING, PersistentDataType.BYTE, PersistentDataType.SHORT,
      PersistentDataType.INTEGER, PersistentDataType.LONG, PersistentDataType.FLOAT,
      PersistentDataType.DOUBLE, PersistentDataType.BOOLEAN, PersistentDataType.BYTE_ARRAY,
      PersistentDataType.INTEGER_ARRAY, PersistentDataType.LONG_ARRAY);

  @SuppressWarnings("unchecked")
  private static <P, C> PersistentDataType<P, C> castType(PersistentDataType<?, ?> type) {
    return (PersistentDataType<P, C>) type;
  }
}
