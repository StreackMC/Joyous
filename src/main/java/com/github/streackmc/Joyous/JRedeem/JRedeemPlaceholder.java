package com.github.streackmc.Joyous.JRedeem;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import com.github.streackmc.Joyous.utils.model_abstract.JoyousPHAPIhandler;

public class JRedeemPlaceholder implements JoyousPHAPIhandler {
  JRedeemPlaceholder() {
  }

  public String onPlaceholderRequest(Player player, @NotNull String params) {
    return null; // 未知占位符返回 null
  }
}
