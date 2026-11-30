package com.github.streackmc.Joyous.JRedeem;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.github.streackmc.Joyous.Entroprix.RewardItem;
import com.github.streackmc.Joyous.JRedeem.data.Cdk;
import com.github.streackmc.Joyous.JRedeem.data.CdkStore;
import com.github.streackmc.Joyous.JRedeem.data.RedeemRecord;
import com.github.streackmc.Joyous.JRedeem.data.RedeemReward;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.jlogger;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * {@code /jredeem} 命令
 * <p>
 * 玩家侧只有一个动作——兑换：
 * 
 * <pre>
 * /jredeem &lt;口令&gt;
 * /jredeem use &lt;口令&gt;     显式形式，口令恰好等于 new/list/info/add 时用这条
 * </pre>
 * 
 * 管理侧（OP）：
 * 
 * <pre>
 * /jredeem new [口令]            不写口令则生成全大写 UUID v4
 * /jredeem add hand &lt;口令&gt;       把主手物品加进奖励
 * /jredeem add cmd &lt;口令&gt; &lt;指令&gt; 加一条指令（支持 [player]）
 * /jredeem info &lt;口令&gt;
 * /jredeem records &lt;口令&gt; [页码]    谁领过、各领了几次、最后一次时间
 * /jredeem reset &lt;口令&gt; &lt;玩家&gt;     清掉某人的记录，让 TA 可以重兑
 * /jredeem setper &lt;口令&gt; &lt;次数&gt;    每人限领次数（-1 不限）
 * /jredeem list
 * /jredeem delete &lt;口令&gt;
 * </pre>
 * 
 * 基础权限是 {@link PermDef#all}，否则普通玩家连兑换都进不来；管理子命令各自 {@code op}。
 *
 * @author kdxiaoyi
 * @author Neonai
 * @since 0.4.1
 */
public class JRedeemCommand {

  /** 命令权限前缀（{@code joyous.commands.<模型>}） */
  private static final String PERM = "joyous.commands.jredeem";

  private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
      .withZone(ZoneId.systemDefault());

  /** 领取记录每页条数：一屏聊天栏大致能看这么多 */
  private static final int RECORDS_PER_PAGE = 8;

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
        PermDef.op(PERM + ".delete", "删除兑换码"),
        PermDef.op(PERM + ".records", "查看兑换码领取记录"),
        PermDef.op(PERM + ".reset", "清除某玩家对兑换码的领取记录"),
        PermDef.op(PERM + ".setper", "调整兑换码的每人限领次数"));

    Joyous.registerCommand(Commands.literal("jredeem")
        .requires(ctx -> ctx.getSender().hasPermission(PERM))
        .then(
            Commands.literal("use")
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> redeem(ctx, StringArgumentType.getString(ctx, "code")))))
        .then(
            Commands.literal("new")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".new"))
                .executes(ctx -> create(ctx, null))
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> create(ctx, StringArgumentType.getString(ctx, "code")))))
        .then(
            Commands.literal("list")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".list"))
                .executes(this::list))
        .then(
            Commands.literal("info")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".info"))
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> info(ctx, StringArgumentType.getString(ctx, "code")))))
        .then(
            Commands.literal("add")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".add"))
                .then(
                    Commands.literal("hand")
                        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".add.hand"))
                        .then(
                            Commands.argument("code", StringArgumentType.word())
                                .executes(ctx -> addHand(ctx, StringArgumentType.getString(ctx, "code")))))
                .then(
                    Commands.literal("cmd")
                        .requires(ctx -> ctx.getSender().hasPermission(PERM + ".add.cmd"))
                        .then(
                            Commands.argument("code", StringArgumentType.word())
                                .then(
                                    Commands.argument("command", StringArgumentType.greedyString())
                                        .executes(ctx -> addCmd(ctx, StringArgumentType.getString(ctx, "code"),
                                            StringArgumentType.getString(ctx, "command")))))))
        .then(
            Commands.literal("delete")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".delete"))
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> delete(ctx, StringArgumentType.getString(ctx, "code")))))
        .then(
            Commands.literal("records")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".records"))
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> records(ctx, StringArgumentType.getString(ctx, "code"), 1))
                        .then(
                            Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> records(ctx, StringArgumentType.getString(ctx, "code"),
                                    IntegerArgumentType.getInteger(ctx, "page"))))))
        .then(
            Commands.literal("reset")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".reset"))
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .then(
                            Commands.argument("player", StringArgumentType.word())
                                .executes(ctx -> reset(ctx, StringArgumentType.getString(ctx, "code"),
                                    StringArgumentType.getString(ctx, "player"))))))
        .then(
            Commands.literal("setper")
                .requires(ctx -> ctx.getSender().hasPermission(PERM + ".setper"))
                .then(
                    Commands.argument("code", StringArgumentType.word())
                        .then(
                            Commands.argument("times", IntegerArgumentType.integer(-1))
                                .executes(ctx -> setPerPlayer(ctx, StringArgumentType.getString(ctx, "code"),
                                    IntegerArgumentType.getInteger(ctx, "times"))))))
        .then(
            // 兜底：/jredeem <口令>
            Commands.argument("code", StringArgumentType.word())
                .executes(ctx -> redeem(ctx, StringArgumentType.getString(ctx, "code"))))
        .build(), "兑换码", Joyous.conf.getListOfString("JRedeem.alias", List.of("cdk", "redeem", "兑换码", "兑换")));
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
      case PLAYER_LIMIT:
        send(player, i18n.tr("jredeem.player_limited", limitLabel(code)));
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

  @SuppressWarnings("null") // 设计角度讲，下列流程正常进行则数据不可能是 Null
  int create(CommandContext<CommandSourceStack> ctx, String code) {
    CommandSender sender = ctx.getSource().getSender();
    RedeemService.CreateResult result = RedeemService.create(code);
    if (result.ok()) {
      String cdkCode = result.cdk().code();
      sender.sendMessage(
          LegacyComponentSerializer.legacySection()
              .deserialize(i18n.tr("jredeem.created", cdkCode))
              .clickEvent(ClickEvent.suggestCommand(cdkCode))
              .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                  LegacyComponentSerializer.legacySection()
                      .deserialize(i18n.tr("system.misc.click_to_copy")))));
      jlogger.info("%s 创建了兑换码 %s", sender.getName(), cdkCode);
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
    send(sender, i18n.tr("jredeem.info_players_line",
        String.valueOf(cdk.uniquePlayers()), limitLabel(cdk.code())));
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
    if (one.stack() != null) {
      // 有快照说明物品带了附魔/NBT 之类的额外组件，告诉管理员这些没被丢掉
      send(sender, i18n.tr("jredeem.add_hand_nbt"));
    }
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

  /**
   * 领取记录：谁领过、各领了几次、最后一次是什么时候
   * <p>
   * 记录按 UUID 聚合，一个玩家只有一行，所以这里翻的是「人」而不是「次」。
   */
  int records(CommandContext<CommandSourceStack> ctx, String code, int page) {
    CommandSender sender = ctx.getSource().getSender();
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    List<RedeemRecord> rows = cdk.recordList();
    if (rows.isEmpty()) {
      send(sender, i18n.tr("jredeem.records_empty", cdk.code()));
      return 0;
    }
    int pages = (rows.size() + RECORDS_PER_PAGE - 1) / RECORDS_PER_PAGE;
    int at = Math.min(Math.max(1, page), pages);
    send(sender, i18n.tr("jredeem.records_header", cdk.code(),
        String.valueOf(rows.size()), String.valueOf(at), String.valueOf(pages)));
    int from = (at - 1) * RECORDS_PER_PAGE;
    int to = Math.min(rows.size(), from + RECORDS_PER_PAGE);
    for (int i = from; i < to; i++) {
      RedeemRecord record = rows.get(i);
      send(sender, i18n.tr("jredeem.records_line", record.displayName(),
          String.valueOf(record.count()),
          TIME_FORMAT.format(Instant.ofEpochMilli(record.last()))));
    }
    return rows.size();
  }

  /**
   * 清除某个玩家对这条码的领取记录，让 TA 可以重新兑换（发错、需重发时用）
   * <p>
   * 只删个人记录，<b>不动</b> {@code has_fulfill}——全局计数是历史事实，
   * 抹掉它会让「这条码一共被兑过多少次」失真。
   */
  int reset(CommandContext<CommandSourceStack> ctx, String code, String target) {
    CommandSender sender = ctx.getSource().getSender();
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    RedeemRecord record = cdk.findRecord(target);
    if (record == null) {
      send(sender, i18n.tr("jredeem.reset_not_found", target));
      return 0;
    }
    cdk.removeRecord(record.player());
    if (!CdkStore.save()) {
      cdk.putRecord(record);
      send(sender, i18n.tr("jredeem.storage_failed"));
      return 0;
    }
    send(sender, i18n.tr("jredeem.reset_ok", record.displayName(), cdk.code()));
    jlogger.info("%s 清除了 %s 对兑换码 %s 的领取记录",
        sender.getName(), record.displayName(), cdk.code());
    return 1;
  }

  /** 每条码的每人限领次数；{@code -1} 表示不限 */
  int setPerPlayer(CommandContext<CommandSourceStack> ctx, String code, int times) {
    CommandSender sender = ctx.getSource().getSender();
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      send(sender, i18n.tr("jredeem.not_found_admin", code));
      return 0;
    }
    int before = cdk.maxPerPlayer();
    cdk.maxPerPlayer(times);
    if (!CdkStore.save()) {
      cdk.maxPerPlayer(before);
      send(sender, i18n.tr("jredeem.storage_failed"));
      return 0;
    }
    send(sender, i18n.tr("jredeem.setper_ok", cdk.code(),
        times < 0 ? i18n.tr("jredeem.info_unlimited") : String.valueOf(times)));
    return 1;
  }

  // ──────────────────────────────────────────────

  /** 每人限次的展示文本；码不存在时给「-」 */
  private static String limitLabel(String code) {
    Cdk cdk = CdkStore.find(code);
    if (cdk == null) {
      return "-";
    }
    return cdk.maxPerPlayer() < 0
        ? i18n.tr("jredeem.info_unlimited")
        : String.valueOf(cdk.maxPerPlayer());
  }

  // ──────────────────────────────────────────────

  /** 统一走 legacy → Component，避免 sendMessage(String) 的旧式渲染 */
  private static void send(CommandSender sender, String legacy) {
    sender.sendMessage(LegacyComponentSerializer.legacySection().deserialize(legacy));
  }
}
