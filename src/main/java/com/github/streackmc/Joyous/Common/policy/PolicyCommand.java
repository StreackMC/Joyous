package com.github.streackmc.Joyous.Common.policy;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.github.streackmc.Joyous.Common.CommonMain;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.Text;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;

/**
 * {@code /updatepolicy} 命令
 * <pre>
 * /updatepolicy            重置所有玩家的阅读状态（含离线玩家），在线玩家立即重新弹窗
 * /updatepolicy &lt;player&gt;   只重置指定玩家（仅在线玩家；重置后立即重新弹窗）
 * </pre>
 * 适合「协议内容更新了，让所有玩家重新看一遍」。
 *
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
public final class PolicyCommand {

  private static final String PERM = CommonMain.NAMES.CMD_PERMISSION_PREFIX("updatepolicy");

  private PolicyCommand() {
  }

  public static void register() {
    Joyous.addPermissions(PermDef.op(PERM, "重置玩家对用户协议的阅读状态"));
    Joyous.registerCommand(Commands.literal("updatepolicy")
        .requires(ctx -> ctx.getSender().hasPermission(PERM))
        .executes(ctx -> resetAll(ctx.getSource()))
        .then(Commands.argument("player", ArgumentTypes.player())
            .requires(ctx -> ctx.getSender().hasPermission("minecraft.selector"))
            .executes(PolicyCommand::resetOne))
        .build(), "重置玩家对用户协议的阅读状态", List.of());
  }

  private static int resetAll(CommandSourceStack source) {
    if (!PolicyHelper.available()) {
      source.getSender().sendMessage(Text.legacy(i18n.tr("common.policyhelper.disabled")));
      return 0;
    }
    PolicyHelper.resetAll();
    List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
    for (Player player : online) {
      PolicyHelper.prompt(player);
    }
    source.getSender().sendMessage(
        Text.legacy(i18n.tr("common.policyhelper.reset_all", online.size())));
    return 1;
  }

  private static int resetOne(CommandContext<CommandSourceStack> ctx) {
    if (!PolicyHelper.available()) {
      ctx.getSource().getSender().sendMessage(Text.legacy(i18n.tr("common.policyhelper.disabled")));
      return 0;
    }
    Player target;
    try {
      target = ctx.getArgument("player", PlayerSelectorArgumentResolver.class)
          .resolve(ctx.getSource()).getFirst();
    } catch (CommandSyntaxException e) {
      ctx.getSource().getSender().sendMessage(Text.legacy(i18n.tr("system.command.target_loss")));
      return 0;
    }
    PolicyHelper.reset(target.getUniqueId());
    PolicyHelper.prompt(target);
    ctx.getSource().getSender().sendMessage(
        Text.legacy(i18n.tr("common.policyhelper.reset_player", target.getName())));
    return 1;
  }
}
