package com.github.streackmc.Joyous.Common.policy;

import java.util.List;

import org.bukkit.Material;

/**
 * 协议弹窗的外形配置
 * <p>
 * 对应 {@code models/Common.yml} 的 {@code policyhelper.ui}。按钮与协议条目采用同一约定：
 * {@code lore} 第一行是显示名，其余行是 Lore；{@code enchantment_glint} 控制附魔光效。
 *
 * @param title       弹窗标题
 * @param titleButton 第一行居中的标题按钮（点击无反应）
 * @param confirm     确认（同意）按钮
 * @param cancel      取消（不同意）按钮
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
public record PolicyUi(String title, Button titleButton, Button confirm, Button cancel) {

  public PolicyUi {
    title = title == null ? "" : title;
    titleButton = titleButton == null ? Button.EMPTY : titleButton;
    confirm = confirm == null ? Button.EMPTY : confirm;
    cancel = cancel == null ? Button.EMPTY : cancel;
  }

  /**
   * 一个按钮的外观
   *
   * @param icon  材质
   * @param lore  第一行是显示名，其余是 Lore（支持 {@code &} 颜色码与 PAPI）
   * @param glint 是否显示附魔光效
   */
  public record Button(Material icon, List<String> lore, boolean glint) {

    /** 兜底空按钮（配置损坏时不让整页画不出来） */
    public static final Button EMPTY = new Button(Material.PAPER, List.of(), false);

    public Button {
      icon = icon == null ? Material.PAPER : icon;
      lore = lore == null ? List.of() : List.copyOf(lore);
    }

    /** 显示名：Lore 第一行；没写或空白时退回材质名 */
    public String name() {
      if (!lore.isEmpty() && lore.get(0) != null && !lore.get(0).isBlank()) {
        return lore.get(0);
      }
      return icon.getKey().getKey();
    }

    /** 除显示名以外的 Lore 行 */
    public List<String> lines() {
      return lore.size() <= 1 ? List.of() : lore.subList(1, lore.size());
    }
  }
}
