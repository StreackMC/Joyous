package com.github.streackmc.Joyous.Entroprix;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.github.streackmc.Joyous.utils.interact.Text;
import com.github.streackmc.Joyous.utils.jlogger;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 奖励里的一件物品
 * <p>
 * v2 的奖励被拆成「指令」与「物品」两部分，这里是物品部分：<b>材质 id + 数量 + 显示名</b>
 * 三个可读字段，外加一个可选的 {@code stack} 快照。
 * <p>
 * <b>为什么需要 {@code stack}</b>：{@code id}/{@code amount}/{@code name} 只能表达「一瓶普通药水」，
 * 表达不了附魔、lore、耐久、{@code custom_data}、药水效果、成书内容。编辑器里 Shift+左键登记
 * 一把附魔剑，只存这三个字段等于是存了一把白板剑。所以额外保存一份
 * {@link ItemStack#serializeAsBytes()} 的 Base64 快照。
 * <p>
 * <b>为什么快照是版本安全的</b>：{@code serializeAsBytes()} 走的是 Paper 的 DataVersion 迁移路径，
 * 字节里带版本号，{@code deserializeBytes()} 时会自动把旧版本的数据组件升级到当前版本。
 * 真正有坑的是 {@code BukkitObjectOutputStream}（Java 原生序列化，绑死类结构）。JSell 与
 * {@code PendingRewards} 用的也都是前一种。
 * <p>
 * <b>三个可读字段仍然是权威</b>：反序列化之后统一用它们覆写——{@code amount} 覆盖堆叠数、
 * {@code id} 覆盖材质（手改了 id 就换材质）、{@code name} 非空时覆盖显示名。所以配置文件依旧
 * 能手改，改了就算数；快照只负责补上「改不出来」的那部分组件。
 * <p>
 * 只有「不平凡」的物品才会写快照——一块普通铁锭、一把未损耗的空白剑仍然只有干净的三行。
 * <p>
 * 三种配置写法都认（见 {@link #from(Object)}）：
 * <pre>
 * item:
 *   - id: diamond        # 完整写法
 *     amount: 3
 *     name: "&b钻石"
 *   - "diamond 3"        # 简写：id + 数量
 *   - "diamond"          # 只有 id，数量按 1
 *   - id: diamond_sword  # 带组件（编辑器登记附魔剑时自动产生）
 *     stack: "AQACAAEAAAAE..."
 * </pre>
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RewardItem {

  private final String id;
  private final int amount;
  /** 用户显式配置的显示名；为 null 时若 {@link #stack} 里有名字就用它 */
  @Nullable
  private final String name;
  /** {@link ItemStack#serializeAsBytes()} 的 Base64 快照；null = 只有三个可读字段 */
  @Nullable
  private final String stack;

  /** 反序列化结果缓存：界面每帧都取名字，不能每次都解一遍 Base64 */
  @Nullable
  private transient ItemStack template;
  private transient boolean templateReady;

  public RewardItem(String id, int amount, @Nullable String name) {
    this(id, amount, name, null);
  }

  public RewardItem(String id, int amount, @Nullable String name, @Nullable String encodedStack) {
    String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    // 与 id() 的约定一致：对外只暴露不带命名空间的材质名，
    // 否则没配 name 的物品在 lore 里会显示成 "minecraft:emerald"
    if (normalized.startsWith("minecraft:")) {
      normalized = normalized.substring("minecraft:".length());
    }
    this.id = normalized;
    this.amount = Math.max(1, amount);
    this.name = (name == null || name.isBlank()) ? null : name;
    this.stack = (encodedStack == null || encodedStack.isBlank()) ? null : encodedStack.trim();
  }

  /**
   * 从一件真实物品登记一条（编辑器 / {@code /jredeem add hand} 用）
   * <p>
   * 只有「不平凡」的物品才写快照：与一个同材质的全新物品 {@code isSimilar} 就说明没有额外组件，
   * 此时保持三行可读配置；否则把完整组件序列化进 {@code stack}。
   */
  public static RewardItem of(ItemStack stack) {
    String id = stack.getType().getKey().getKey();
    int amount = Math.max(1, stack.getAmount());
    String encoded = isPlain(stack) ? null : encode(stack);
    // 有快照时不再单独抽纯文本显示名：颜色/斜体这些只有 stack 保得住，
    // 抽成纯文本再写回去反而会把带色名字洗成白字
    String display = encoded == null ? plainDisplayName(stack) : null;
    return new RewardItem(id, amount, display, encoded);
  }

  /**
   * 解析一行配置
   *
   * @param raw Map（id/amount/name/stack）或字符串（{@code "id"} / {@code "id 数量"}）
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
      Object rawStack = map.get("stack");
      return new RewardItem(id.toString(), amount, nameObj == null ? null : nameObj.toString(),
          rawStack == null ? null : rawStack.toString());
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

  /** 配置里写的显示名；没写返回 null（此时名字可能来自 {@link #stack}） */
  @Nullable
  public String name() {
    return name;
  }

  /** 完整物品快照（Base64）；没有则是 null */
  @Nullable
  public String stack() {
    return stack;
  }

  /** 有快照但解析不出来（Base64 被改坏、或跨大版本失效），此时会退回三个可读字段 */
  public boolean snapshotBroken() {
    return stack != null && template() == null;
  }

  /** 换一个显示名，保留其余字段（编辑器改名字用，避免漏掉 stack） */
  public RewardItem withName(@Nullable String newName) {
    return new RewardItem(id, amount, newName, stack);
  }

  /** 换一个堆叠数，保留其余字段 */
  public RewardItem withAmount(int newAmount) {
    return new RewardItem(id, newAmount, name, stack);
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

  /** Lore 里使用的名字：配置的 name → 快照里的显示名 → 材质 id */
  public String displayName() {
    if (name != null) {
      return name;
    }
    ItemStack snapshot = template();
    if (snapshot != null) {
      String fromSnapshot = plainDisplayName(snapshot);
      if (fromSnapshot != null) {
        return fromSnapshot;
      }
    }
    return id;
  }

  /**
   * 造一件真实物品
   * <p>
   * 有快照就以快照为底，再用三件可读字段覆写：堆叠数、材质（手改了 id 就换）、显示名。
   * 快照缺失或解析失败时不抛异常，降级成「材质 + 数量 + 名字」——配置永远不会因为一条坏 Base64
   * 而整个读不出来。
   */
  public ItemStack create() {
    return create(null);
  }

  /**
   * 造一件真实物品（显示名里的 PAPI 用 {@code viewer} 解析）
   *
   * @param viewer 解析上下文，可为 null
   */
  public ItemStack create(@Nullable org.bukkit.entity.Player viewer) {
    ItemStack snapshot = template();
    if (snapshot != null) {
      ItemStack out = snapshot.clone();
      out.setAmount(amount);
      Material material = material();
      if (material != Material.AIR && out.getType() != material) {
        // 手改了 id：换材质。类型一变，原有 meta 未必还兼容，交给服务端按新类型重建
        out.setType(material);
      }
      if (name != null) {
        ItemMeta meta = out.getItemMeta();
        if (meta != null) {
          meta.displayName(Text.component(viewer, name));
          out.setItemMeta(meta);
        }
      }
      return out;
    }

    Material material = material();
    if (material == Material.AIR) {
      jlogger.warn("Entroprix 奖励物品 [%s] 不是合法材质，已跳过", id);
      material = Material.STONE;
    }
    ItemStack out = new ItemStack(material, amount);
    if (name != null) {
      ItemMeta meta = out.getItemMeta();
      if (meta != null) {
        meta.displayName(Text.component(viewer, name));
        out.setItemMeta(meta);
      }
    }
    return out;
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
    if (stack != null) {
      map.put("stack", stack);
    }
    return map;
  }

  @Override
  public String toString() {
    return id + " x" + amount + (stack == null ? "" : " (+nbt)");
  }

  // ──────────────────────────────────────────────
  // 序列化
  // ──────────────────────────────────────────────

  /**
   * 反序列化快照（带缓存）
   *
   * @return 解出来的模板物品；没有快照或解析失败返回 null
   */
  @Nullable
  private ItemStack template() {
    if (templateReady) {
      return template;
    }
    templateReady = true;
    if (stack == null) {
      return null;
    }
    try {
      template = ItemStack.deserializeBytes(Base64.getDecoder().decode(stack));
    } catch (RuntimeException e) {
      // 换过 Minecraft 大版本、手改坏了 Base64、或者是从别处拷来的数据：
      // 记一条警告然后退回三件可读字段，不给服务器抛异常
      jlogger.warn("Entroprix 奖励物品 [%s] 的 stack 快照无法解析，已退回 id/amount/name：%s",
          id, e.getMessage());
      template = null;
    }
    return template;
  }

  private static String encode(ItemStack stack) {
    try {
      return Base64.getEncoder().encodeToString(stack.serializeAsBytes());
    } catch (RuntimeException e) {
      jlogger.warn("Entroprix 无法为奖励物品 [%s] 生成 stack 快照，只保存 id/amount/name：%s",
          stack.getType(), e.getMessage());
      return null;
    }
  }

  /** 与同材质的全新物品相似 = 没有任何额外组件，不需要快照 */
  private static boolean isPlain(ItemStack stack) {
    try {
      return stack.isSimilar(new ItemStack(stack.getType(), stack.getAmount()));
    } catch (RuntimeException e) {
      // 判断不了就按「有组件」处理：多存一份快照只是配置变长，不会丢数据
      return false;
    }
  }

  @Nullable
  private static String plainDisplayName(ItemStack stack) {
    ItemMeta meta = stack.getItemMeta();
    if (meta == null || !meta.hasDisplayName()) {
      return null;
    }
    var component = meta.displayName();
    if (component == null) {
      return null;
    }
    String plain = PlainTextComponentSerializer.plainText().serialize(component);
    return plain.isBlank() ? null : plain;
  }
}
