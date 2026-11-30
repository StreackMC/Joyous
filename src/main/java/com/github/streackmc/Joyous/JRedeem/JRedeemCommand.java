package com.github.streackmc.Joyous.JRedeem;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.Entroprix.RewardItem;
import com.github.streackmc.Joyous.JRedeem.data.Cdk;
import com.github.streackmc.Joyous.JRedeem.data.CdkStore;
import com.github.streackmc.Joyous.JRedeem.data.RedeemReward;
import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.jlogger;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * {@code /jredeem} 命令
 * <p>
 * 玩家侧只有一个动作——兑换：
 * <pre>
 * /jredeem &lt;口令&gt;
 * /jredeem use &lt;口令&gt;     显式形式，口令恰好等于 new/list/info/add 时用这条
 * </pre>
 * 管理侧（OP）：
 * <pre>
 * /jredeem new [口令]            不写口令则生成全大写 UUID v4
 * /jredeem add hand &lt;口令&gt;       把主手物品加进奖励
 * /jredeem add cmd &lt;口令&gt; &lt;指令&gt; 加一条指令（支持 [player]）
 * /jredeem info &lt;口令&gt;
 * /jredeem list
 * /jredeem delete &lt;口令&gt;
 * </pre>
 * 基础权限是 {@link PermDef#all}，否则普通玩家连兑换都进不来；管理子命令各自 {@code op}。
 *
 * @author kdxiaoyi
 * @author Neonai
 * @since 0.4.1
 */
public class JRedeemCommand {

  /** 命令权限前缀（{@code joyous.commands.<模型>}） */
  private static final String PERM = "joyous.commands.jredeem";

  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

  JRedeemCommand() {
  }

  final void register() {
    Joyous.addPermissions(
      // 兑换是所有玩家都要用的，不能设成 op
      PermDef.all(PERM, "使用兑换码"),
      PermDef.op(PERM + ".new", "创建兑换码"),
      PermDef.op(PERM + ".list", "列出兑换码"),
      PermDef.op(PERM + ".info", "查看兑换码"),
      PermDef.op(PERM + ".add", "编辑兑换码奖励"),
      PermDef.op(PERM + ".add.hand", "把手持物品加入兑换码"),
      PermDef.op(PERM + ".add.cmd", "把指令加入兑换码"),
      PermDef.op(PERM + ".delete", "删除兑换码")
    );

    Joyous.registerCommand(Commands.literal("jredeem")
      .requires(ctx -> ctx.getSender().hasPermission(PERM))
      .then(
        Commands.literal("use")
        .then(
          Commands.argument("code", StringArgumentType.word())
          .executes(ctx -> redeem(ctx, StringArgumentType.getString(ctx, "code")))
        )
      ).then(
        Commands.literal("new")
        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".new"))
        .executes(ctx -> create(ctx, null))
        .then(
          Commands.argument("code", StringArgumentType.word())
          .executes(ctx -> create(ctx, StringArgumentType.getString(ctx, "code")))
        )
      ).then(
        Commands.literal("list")
        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".list"))
        .executes(this::list)
      ).then(
        Commands.literal("info")
        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".info"))
        .then(
          Commands.argument("code", StringArgumentType.word())
          .executes(ctx -> info(ctx, StringArgumentType.getString(ctx, "code")))
        )
      ).then(
        Commands.literal("add")
        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".add"))
        .then(
          Commands.literal("hand")
          .requires(ctx -> ctx.getSender().hasPermission(PERM + ".add.hand"))
          .then(
            Commands.argument("code", StringArgumentType.word())
            .executes(ctx -> addHand(ctx, StringArgumentType.getString(ctx, "code")))
          )
        ).then(
          Commands.literal("cmd")
          .requires(ctx -> ctx.getSender().hasPermission(PERM + ".add.cmd"))
          .then(
            Commands.argument("code", StringArgumentType.word())
            .then(
              Commands.argument("command", StringArgumentType.greedyString())
              .executes(ctx -> addCmd(ctx, StringArgumentType.getString(ctx, "code"),
                  StringArgumentType.getString(ctx, "command")))
            )
          )
        )
      ).then(
        Commands.literal("delete")
        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".delete"))
        .then(
          Commands.argument("code", StringArgumentType.word())
          .executes(ctx -> delete(ctx, StringArgumentType.getString(ctx, "code")))
        )
      ).then(
        // 兜底：/jredeem <口令>
        Commands.argument("code", StringArgumentType.word())
        .executes(ctx -> redeem(ctx, StringArgumentType.getString(ctx, "code")))
      ).build(), "兑换码", Joyous.conf.getListOfString("JRedeem.alias", List.of("cdk")));
  }

  // ──────────────────────────────────────────────
  // 玩家
  // ──────────────────────────────────────────────

  int redeem(CommandContext<CommandSourceStack> ctx, String code) {
    CommandSender sender = ctx.getSource().getSender();
    if (!(sender instanceof Player player)) {
      send(sender, i18n.tr("jredeem.player_only"));
      return 0;
    }
    RedeemService.Status status = RedeemService.redeem(player, code);
    switch (status) {
      case OK:
        send(player, i18n.tr("jredeem.redeemed"));
        return 1;
      case NOT_FOUND:
        send(player, i18n.tr("jredeem.not_found"));
        return 0;
      case EXPIRED:
        send(player, i18n.tr("jredeem.expired"));
        return 0;
      case EXHAUSTED:
        send(player, i18n.tr("jredeem.exhausted"));
        return 0;
      case EMPTY:
        send(player, i18n.tr("jredeem.empty"));
        return 0;
      case STORAGE_FAILED:
      default:
        send(player, i18n.tr("jredeem.storage_failed"));
        return 0;
    }
  }

  // ──────────────────────────────────────────────
  // 管理
  // ──────────────────────────────────────────────

  int create(CommandContext<CommandSourceStack> ctx, String code) {
    CommandSender sender = ctx.getSource().getSender();
    RedeemService.CreateResult result = RedeemService.create(code);
    if (result.ok()) {
      send(sender, i18n.tr("jredeem.created", result.cdk().code()));
      jlogger.info("%s 创建了兑换码 %s", sender.getName(), result.cdk().code());
      return 1;
    }
    switch (result.errorKey()) {
      case "exists":
        send(sender, i18n.tr("jredeem.code_exists", code));
        break;
      case "too_long":
        send(sender, i18n.tr("jredeem.code_too_long"));
        break;
      case "invalid":
        send(sender, i18n.tr("jredeem.code_invalid"));
        break;
      case "storage_failed":
        send(sender, i18n.tr("jredeem.storage_failed"));
        break;
      case "empty":
      default:
        send(sender, i18n.tr("jredeem.code_empty"));
        break;
    }
    return 0;
  }

  int list(CommandContext<CommandSourceStack> ctx) {
    CommandSender sender = ctx.getSource().getSender();
    List<Cdk> all = CdkStore.all();
    send(sender, i18n.tr("jredeem.list_header", all.size()));
    for (Cdk cdk : all) {
      send(sender, i18n.tr("jredeem.list_line", cdk.code(),
          String.valueOf(cdk.hasFulfill()),
          cdk.maxFulfill() < 0 ? "∞" : String.valueOf(cdk.maxFulfill())));
    }
    return all.size();
  }

  int info(CommandContext<CommandSourceStack> ctx, String code) {
    CommandSender sender = ctx.getSource().getSender();
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    send(sender, i18n.tr("jredeem.info_header", cdk.code()));
    send(sender, i18n.tr("jredeem.info_line",
        cdk.created() <= 0 ? "-" : TIME_FORMAT.format(Instant.ofEpochMilli(cdk.created())),
        cdk.expires() <= 0 ? i18n.tr("jredeem.info_never") : TIME_FORMAT.format(Instant.ofEpochMilli(cdk.expires())),
        String.valueOf(cdk.hasFulfill()),
        cdk.maxFulfill() < 0 ? "∞" : String.valueOf(cdk.maxFulfill()),
        String.valueOf(cdk.reward().cmd().size()),
        String.valueOf(cdk.reward().item().size())));
    return 1;
  }

  int addHand(CommandContext<CommandSourceStack> ctx, String code) {
    CommandSender sender = ctx.getSource().getSender();
    if (!(sender instanceof Player player)) {
      send(sender, i18n.tr("jredeem.player_only"));
      return 0;
    }
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    ItemStack hand = player.getInventory().getItemInMainHand();
    if (hand.getType().isAir()) {
      send(sender, i18n.tr("jredeem.add_hand_empty"));
      return 0;
    }
    RewardItem one = RewardItem.of(hand);
    RedeemReward reward = cdk.reward();
    reward.addItem(one);
    if (!CdkStore.save()) {
      reward.item().remove(reward.item().size() - 1);
      send(sender, i18n.tr("jredeem.storage_failed"));
      return 0;
    }
    send(sender, i18n.tr("jredeem.add_hand_ok", one.id(), String.valueOf(one.amount())));
    return 1;
  }

  int addCmd(CommandContext<CommandSourceStack> ctx, String code, String command) {
    CommandSender sender = ctx.getSource().getSender();
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    RedeemReward reward = cdk.reward();
    if (!reward.addCommand(command)) {
      send(sender, i18n.tr("jredeem.add_cmd_empty"));
      return 0;
    }
    if (!CdkStore.save()) {
      reward.cmd().remove(reward.cmd().size() - 1);
      send(sender, i18n.tr("jredeem.storage_failed"));
      return 0;
    }
    send(sender, i18n.tr("jredeem.add_cmd_ok", command.trim()));
    return 1;
  }

  int delete(CommandContext<CommandSourceStack> ctx, String code) {
    CommandSender sender = ctx.getSource().getSender();
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    if (!CdkStore.remove(code)) {
      send(sender, i18n.tr("jredeem.storage_failed"));
      return 0;
    }
    send(sender, i18n.tr("jredeem.deleted", cdk.code()));
    jlogger.info("%s 删除了兑换码 %s", sender.getName(), cdk.code());
    return 1;
  }

  // ──────────────────────────────────────────────

  /** 统一走 legacy → Component，避免 sendMessage(String) 的旧式渲染 */
  private static void send(CommandSender sender, String legacy) {
    sender.sendMessage(LegacyComponentSerializer.legacySection().deserialize(legacy));
  }
}
