package com.github.streackmc.Joyous.Entroprix;

import java.util.List;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;

import com.github.streackmc.Joyous.utils.interact.Text;
import com.github.streackmc.Joyous.utils.jlogger;

/**
 * 搜索弹窗里的占位物品（玻璃板）
 * <p>
 * 与 JwardChest 的 {@code WardGui} 保持同一套约定：<b>一个 item_model 键 + 两个
 * custom_model_data 字符串</b>，资源包用 {@code minecraft:select} 读这两个字符串决定画哪张贴图。
 * <pre>
 *   strings[0] = 品质：档位 id（common / normal / up）；分隔条为 placeholder.none-rarity
 *   strings[1] = 状态：searching（搜索中）/ separator（分隔条）
 * </pre>
 * 于是「档位 × 状态」的贴图矩阵完全由资源包声明，插件不再按状态挑模型键。
 * <p>
 * 所有文本都走 {@link Text#component(Player, String)}：{@code &} 颜色码与 PAPI 一处解析，
 * 不再出现「标题解析了、物品名没解析」这种半套逻辑。
 *
 * @author Neonai
 * @since 0.4.1
 */
final class EntroprixPane {

  /** 状态名：搜索中 */
  static final String STATE_SEARCHING = "searching";
  /** 状态名：分隔条 */
  static final String STATE_SEPARATOR = "separator";

  private EntroprixPane() {
  }

  /** 分隔条与不可用按钮共用的玻璃板 */
  static ItemStack separator(@Nullable Player viewer) {
    return build(EntroprixConf.separatorMaterial(), EntroprixConf.separatorName(),
        EntroprixConf.separatorLore(), EntroprixConf.placeholderNoneRarity(),
        EntroprixConf.separatorItemModel(), STATE_SEPARATOR, viewer);
  }

  /**
   * 「搜索中」占位的一帧
   *
   * @param kind     该格所属档位（提供 strings[0] 与模型键）
   * @param material 此刻的材质（平时 / 紧急窗口各不同，由调用方算好）
   * @param name     此刻的显示名（已按档位配色）
   * @param lore     固定的说明文本，可为 null
   * @param viewer   解析 PAPI 用
   */
  static ItemStack searching(RewardKind kind, Material material, String name,
      @Nullable List<String> lore, @Nullable Player viewer) {
    return build(material, name, lore == null ? List.of() : lore, kind.key(),
        kind.itemModel(), STATE_SEARCHING, viewer);
  }

  /**
   * 通用占位构造
   *
   * @param rarity    写进 {@code strings[0]} 的品质位；null 时不写 custom_model_data
   * @param itemModel {@code item_model} 键；空白表示不写模型组件
   */
  private static ItemStack build(Material material, String name, List<String> lore,
      @Nullable String rarity, @Nullable String itemModel, String state, @Nullable Player viewer) {
    ItemStack item = new ItemStack(material);
    ItemMeta meta = item.getItemMeta();
    if (meta == null) {
      return item;
    }
    // 哪怕是空字符串也要写：否则客户端会把材质默认名（Gray Stained Glass Pane）显示出来
    meta.displayName(Text.component(viewer, name == null ? "" : name));
    List<net.kyori.adventure.text.Component> lines = Text.components(viewer, lore);
    if (!lines.isEmpty()) {
      meta.lore(lines);
    }
    applyModel(meta, rarity, state, itemModel);
    item.setItemMeta(meta);
    return item;
  }

  /**
   * 写「物品模型映射」的两个组件
   * <p>
   * 与 JwardChest 一致：{@code item_model} 留空时完全不写组件（客户端显示材质本色，
   * 没配资源包也不会变成缺失模型的紫黑格）。
   */
  private static void applyModel(ItemMeta meta, @Nullable String rarity, String state,
      @Nullable String itemModel) {
    if (itemModel == null || itemModel.isBlank()) {
      return;
    }
    NamespacedKey key = parseKey(itemModel);
    if (key == null) {
      return;
    }
    meta.setItemModel(key);

    CustomModelDataComponent modelData = meta.getCustomModelDataComponent();
    if (modelData == null) {
      jlogger.warn("Entroprix 无法写入 custom_model_data（服务端未提供该组件），占位将退回默认贴图");
      return;
    }
    modelData.setStrings(List.of(rarity == null ? "" : rarity, state));
    meta.setCustomModelDataComponent(modelData);
  }

  /**
   * 解析配置里的 {@code item_model} 键
   * <p>
   * 带 {@code :} 的按「命名空间:路径」解析；不带 {@code :} 的视为 {@code minecraft} 命名空间。
   *
   * @return 模型键；非法返回 null（不让配置写错拖垮整个搜索流程）
   */
  @Nullable
  private static NamespacedKey parseKey(String raw) {
    String value = raw.trim();
    try {
      return value.contains(":") ? NamespacedKey.fromString(value) : NamespacedKey.minecraft(value);
    } catch (Exception e) {
      jlogger.warn("Entroprix 占位物品的 item-model [%s] 非法，已忽略：%s", value,
          e.getLocalizedMessage(), e);
      return null;
    }
  }
}
