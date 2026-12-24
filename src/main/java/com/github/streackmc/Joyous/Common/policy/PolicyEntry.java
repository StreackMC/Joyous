package com.github.streackmc.Joyous.Common.policy;

import java.util.List;

import org.bukkit.Material;

/**
 * 一条协议链接（用户协议、隐私政策……）
 * <p>
 * 对应 {@code models/Common.yml} 里 {@code policyhelper.items} 的一项。
 * {@code lore} 的<b>第一行</b>作为按钮的显示名，其余行作为按钮的 Lore；
 * {@code url} 必须是以 {@code http}/{@code https} 开头的链接。
 *
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
public record PolicyEntry(Material icon, List<String> lore, String url, boolean glint) {

  public PolicyEntry {
    icon = icon == null ? Material.PAPER : icon;
    lore = lore == null ? List.of() : List.copyOf(lore);
    url = url == null ? "" : url;
  }

  /** 按钮显示名：Lore 第一行；没写或空白时退回材质名 */
  public String title() {
    if (!lore.isEmpty() && lore.get(0) != null && !lore.get(0).isBlank()) {
      return lore.get(0);
    }
    return icon.getKey().getKey();
  }

  /** 除显示名以外的 Lore 行 */
  public List<String> extraLore() {
    return lore.size() <= 1 ? List.of() : lore.subList(1, lore.size());
  }
}
