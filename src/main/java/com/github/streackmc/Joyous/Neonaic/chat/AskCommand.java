package com.github.streackmc.Joyous.Neonaic.chat;

import java.util.List;
import java.util.regex.Pattern;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.github.streackmc.Joyous.Neonaic.NeonaicSubsystem;
import com.github.streackmc.Joyous.Neonaic.NeonaicText;
import com.github.streackmc.Joyous.utils.jlogger;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;

/**
 * {@code /ask <问题>}：等价于在公屏 {@code @Bot 问题}，但回复只有提问者能看到。
 * <p>
 * Neonaic 只按 {@code @} 命中决定是否回话，所以本端把问题拼成 {@code @Bot 问题}
 * 走正常的 {@code chat.publish}，再把应答渲染进提问者的私聊（{@code private-*} 格式）。
 * 命令名、@ 名与开关都在 {@code models/Neonaic.yml} 的 {@code ask} 段里配置。
 *
 * @since 0.4.1
 * @author Neonai
 */
public class AskCommand {

  /** Brigadier 只接受这种形式的字面量命令名 */
  private static final Pattern VALID_NAME = Pattern.compile("[a-z0-9_-]{1,32}");

  private final NeonaicSubsystem subsystem;

  public AskCommand(NeonaicSubsystem subsystem) {
    this.subsystem = subsystem;
  }

  public void register() {
    String name = commandName();

    Joyous.addPermissions(
        PermDef.all("joyous.commands.neonaic.ask", "向 Neonaic 私聊提问"));

    Joyous.registerCommand(
        Commands.literal(name)
            .requires(ctx -> ctx.getSender().hasPermission("joyous.commands.neonaic.ask"))
            .executes(ctx -> usage(ctx, name))
            .then(Commands.argument("text", StringArgumentType.greedyString())
                .executes(this::ask))
            .build(),
        "向 Neonaic 提问（回复只显示给自己）",
        List.of());
  }

  /** 配置里的命令名；非法时回退到 {@code ask} */
  private String commandName() {
    String configured = subsystem.config() == null ? "" : subsystem.config().askCommand();
    if (configured == null || configured.isBlank()) return "ask";
    String name = configured.trim().toLowerCase();
    if (VALID_NAME.matcher(name).matches()) return name;
    jlogger.warn("[Neonaic] ask.command 非法（%s），回退为 ask", configured);
    return "ask";
  }

  private int ask(CommandContext<CommandSourceStack> ctx) {
    CommandSender sender = ctx.getSource().getSender();
    if (!(sender instanceof Player player)) {
      NeonaicText.send(sender, NeonaicText.tr("neonaic.ask.player-only"));
      return 0;
    }

    String question = StringArgumentType.getString(ctx, "text").trim();
    if (question.isEmpty()) {
      return usage(ctx, commandName());
    }

    if (!subsystem.isPeerReady()) {
      NeonaicText.send(player, NeonaicText.tr("neonaic.ask.bridge-not-ready"));
      return 0;
    }

    String mention = subsystem.askMention();
    if (mention.isBlank()) {
      NeonaicText.send(player, NeonaicText.tr("neonaic.ask.no-mention"));
      return 0;
    }

    ChatBridge chat = subsystem.chatBridge();
    if (chat == null) {
      NeonaicText.send(player, NeonaicText.tr("neonaic.ask.bridge-not-ready"));
      return 0;
    }

    chat.ask(player, mention, question);
    NeonaicText.send(player, NeonaicText.tr("neonaic.ask.pending", mention));
    return 1;
  }

  private int usage(CommandContext<CommandSourceStack> ctx, String name) {
    NeonaicText.send(ctx.getSource().getSender(), NeonaicText.tr("neonaic.ask.usage", name));
    return 0;
  }
}
