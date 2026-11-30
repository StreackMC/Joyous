package com.github.streackmc.Joyous.Entroprix;

import java.util.List;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.PageArbiter;
import com.github.streackmc.Joyous.utils.interact.Text;
import com.github.streackmc.Joyous.utils.interact.PagePriorityEnum;
import com.github.streackmc.Joyous.utils.jlogger;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public class EntroprixCommand {

  /** 命令权限前缀（{@code joyous.commands.<模型>}） */
  private static final String PERM = "joyous.commands.entroprix";

  EntroprixCommand() {
  }

  final void register() {
    // 命令权限统一为 joyous.commands.<模型>.<命令>[.<子类型>]
    Joyous.addPermissions(
      PermDef.op(PERM),
      PermDef.op(PERM + ".guarantee"),
      PermDef.op(PERM + ".guarantee.get"),
      PermDef.op(PERM + ".guarantee.get.tries"),
      PermDef.op(PERM + ".guarantee.get.counts"),
      PermDef.op(PERM + ".guarantee.set"),
      PermDef.op(PERM + ".guarantee.set.tries"),
      PermDef.op(PERM + ".guarantee.set.counts"),
      PermDef.op(PERM + ".guarantee.reset"),
      PermDef.op(PERM + ".roll"),
      PermDef.op(PERM + ".edit")
    );
    Joyous.registerCommand(Commands.literal("entroprix")
      .then(
        Commands.literal("edit")
        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".edit"))
        .then(
          Commands.argument("pool", StringArgumentType.string())
          .executes(ctx -> edit(ctx)) // /entroprix edit <pool>
        )
      ).then(
        Commands.argument("player", ArgumentTypes.player())
        .requires(ctx -> ctx.getSender().hasPermission("minecraft.selector"))
        .then(
          Commands.literal("guarantee")
          .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee"))
          .then(
            Commands.argument("id", StringArgumentType.string())
            .then(
              Commands.literal("get")
              .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.get"))
              .executes(ctx -> { return guarantee_get(ctx, ""); })// /entroprix <player> guarantee <id> get
              .then(
                Commands.literal("tries")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.get.tries"))
                .executes(ctx -> { return guarantee_get(ctx, GUARANTEE_TYPE.TRIES); })// /entroprix <player> guarantee <id> get tries
              ).then(
                Commands.literal("counts")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.get.counts"))
                .executes(ctx -> { return guarantee_get(ctx, GUARANTEE_TYPE.COUNTS); })// /entroprix <player> guarantee <id> get tries
              )
            ).then(
              Commands.literal("reset")
              .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.reset"))
              .executes(ctx -> { return guarantee_reset(ctx); }) // /entroprix <player> guarantee <id> reset
            ).then(
              Commands.literal("set")
              .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.set"))
              .then(
                Commands.literal("tries")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.set.tries"))
                .then(
                  Commands.argument("value", IntegerArgumentType.integer(0))
                  .executes(ctx -> { return guarantee_set(ctx, GUARANTEE_TYPE.TRIES, IntegerArgumentType.getInteger(ctx, "value")); })// /entroprix <player> guarantee <id> set tries <value>
                )
              ).then(
                Commands.literal("counts")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".guarantee.set.counts"))
                .then(
                  Commands.argument("value", IntegerArgumentType.integer(0))
                  .executes(ctx -> { return guarantee_set(ctx, GUARANTEE_TYPE.COUNTS, IntegerArgumentType.getInteger(ctx, "value")); })// /entroprix <player> guarantee <id> set tries <value>
                )
              )
            )
          )
        ).then(
          Commands.literal("roll")
            .then(
              Commands.argument("poolName", StringArgumentType.string())
              .requires(ctx -> ctx.getSender().hasPermission(PERM + ".roll"))
              .executes(ctx -> { return roll(ctx, 1);}) // /entroprix <player> roll <poolName>
              .then(
                Commands.argument("times", IntegerArgumentType.integer(1))
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".roll"))
                .executes(ctx -> { return roll(ctx, IntegerArgumentType.getInteger(ctx, "times"));}) // /entroprix <player> roll <poolName> [times]
              )
            )
        )
      ).build(), "熵流抽卡", Joyous.conf.getListOfString("entroprix.alias", List.of("gacha")));
  }
  
  /** {@code /entroprix edit <pool>}：打开奖励编辑界面 */
  int edit(CommandContext<CommandSourceStack> ctx) {
    String pool = StringArgumentType.getString(ctx, "pool");
    CommandSender sender = ctx.getSource().getSender();
    if (!(sender instanceof Player player)) {
      sender.sendMessage(Text.legacy(i18n.tr("entroprix.editor.player_only")));
      return 0;
    }
    if (!RewardPools.exists(pool)) {
      sender.sendMessage(Text.legacy(i18n.tr("entroprix.pool.unknown", pool)));
      return 0;
    }
    PageArbiter.get().open(player, new EntroprixEditorPage(pool), PagePriorityEnum.REPLACE);
    return 1;
  }

  int roll(CommandContext<CommandSourceStack> ctx, int times) {
    String name = StringArgumentType.getString(ctx, "poolName");
    CommandSender sender = ctx.getSource().getSender();
    Player player;

    try {// 读取玩家
      player = ctx.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(ctx.getSource()).getFirst();
    } catch (CommandSyntaxException e) {
      jlogger.debug("无法设置为指定玩家触发抽卡：%s", e.getLocalizedMessage(), e);
      sender.sendMessage(Text.legacy(i18n.tr("system.command.player_loss", e.getLocalizedMessage())));
      return 0;
    }
    try {
      EntroprixMain.roll(player, name, times);
    } catch (Exception e) {
      sender.sendMessage(Text.legacy(e.getLocalizedMessage()));
      jlogger.severe("无法为 %s 在卡池 [%s] 中抽卡：%s", player.getName(), name, e.getLocalizedMessage(), e);
      return 0;
    }
    return 1;
  }

  static class GUARANTEE_TYPE {
    final static String TRIES = "tries";
    final static String COUNTS = "counts";
  }

  int guarantee_set(CommandContext<CommandSourceStack> ctx, String type, int times) {
    String name = StringArgumentType.getString(ctx, "id");
    CommandSender sender = ctx.getSource().getSender();
    Player player;

    try {// 读取玩家
      player = ctx.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(ctx.getSource()).getFirst();
    } catch (CommandSyntaxException e) {
      jlogger.debug("无法设置为指定玩家设置保底状态：%s", e.getLocalizedMessage(), e);
      sender.sendMessage(Text.legacy(i18n.tr("system.command.player_loss", e.getLocalizedMessage())));
      return 0;
    }

    switch (type) {
      case GUARANTEE_TYPE.COUNTS:
        EntroprixMain.Guarantee.setCounts(player, name, times);
        sender.sendMessage(Text.legacy(i18n.tr("entroprix.set.counts",
            LegacyComponentSerializer.legacySection().serialize(player.displayName()), name, times)));
        return 1;
      case GUARANTEE_TYPE.TRIES:
        EntroprixMain.Guarantee.setTries(player, name, times);
        sender.sendMessage(Text.legacy(i18n.tr("entroprix.set.tries",
            LegacyComponentSerializer.legacySection().serialize(player.displayName()), name, times)));
        return 1;
      default:
        return 0;
    }
  }

  int guarantee_reset(CommandContext<CommandSourceStack> ctx) {
    String name = StringArgumentType.getString(ctx, "id");
    CommandSender sender = ctx.getSource().getSender();
    Player player;

    try {// 读取玩家
      player = ctx.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(ctx.getSource()).getFirst();
    } catch (CommandSyntaxException e) {
      jlogger.debug("无法设置为指定玩家设置保底状态：%s", e.getLocalizedMessage(), e);
      sender.sendMessage(Text.legacy(i18n.tr("system.command.player_loss", e.getLocalizedMessage())));
      return 0;
    }
    EntroprixMain.Guarantee.setCounts(player, name, 0);
    EntroprixMain.Guarantee.setTries(player, name, 0);
    sender.sendMessage(Text.legacy(i18n.tr("entroprix.set.reset",
        LegacyComponentSerializer.legacySection().serialize(player.displayName()), name)));
    return 1;
  }

  int guarantee_get(CommandContext<CommandSourceStack> ctx, String type) {
    String name = StringArgumentType.getString(ctx, "id");
    CommandSender sender = ctx.getSource().getSender();
    Player player;

    try {// 读取玩家
      player = ctx.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(ctx.getSource()).getFirst();
    } catch (CommandSyntaxException e) {
      jlogger.debug("无法获取玩家的保底状态：%s", e.getLocalizedMessage(), e);
      sender.sendMessage(Text.legacy(i18n.tr("system.command.player_loss", e.getLocalizedMessage())));
      return 0;
    }

    // 读取数据
    Integer counts_times = EntroprixMain.Guarantee.getCounts(player, name);
    Integer tries_times = EntroprixMain.Guarantee.getTries(player, name);
    String who = i18n.tr("system.i18n.you");
    if (!sender.equals(player)) {
      who = LegacyComponentSerializer.legacySection().serialize(player.displayName());
    }

    switch (type) {
      case "":
        sender.sendMessage(Text.legacy(i18n.tr("entroprix.get.normal", who, counts_times, name, tries_times)));
        return 1;
      case GUARANTEE_TYPE.COUNTS:
        sender.sendMessage(Text.legacy(i18n.tr("entroprix.get.counts", who, name, counts_times)));
        return counts_times;
      case GUARANTEE_TYPE.TRIES:
        sender.sendMessage(Text.legacy(i18n.tr("entroprix.get.tries", who, name, tries_times)));
        return tries_times;
      default:
        return 0;
    }
  }
}
