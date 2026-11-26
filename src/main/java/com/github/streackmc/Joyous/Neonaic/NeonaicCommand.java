package com.github.streackmc.Joyous.Neonaic;

import java.util.List;

import org.bukkit.command.CommandSender;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.mojang.brigadier.context.CommandContext;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;

/**
 * Neonaic 管理命令。
 * <p>
 * V3 起本端只负责聊天收发，命令面收敛为桥接的查看与启停：
 * {@code /neonaic [bridge] status|start|stop|restart}。
 *
 * @since 0.3.0
 */
public class NeonaicCommand {

  private final NeonaicSubsystem subsystem;

  public NeonaicCommand(NeonaicSubsystem subsystem) {
    this.subsystem = subsystem;
  }

  public void register() {
    Joyous.addPermissions(
        PermDef.op("joyous.commands.neonaic.status", "查看与管理 Neonaic 桥接状态"));

    Joyous.registerCommand(
        Commands.literal("neonaic")
            .requires(ctx -> ctx.getSender().hasPermission("joyous.commands.neonaic.status"))
            .executes(this::status)
            .then(Commands.literal("bridge")
                .requires(ctx -> ctx.getSender().hasPermission("joyous.commands.neonaic.status"))
                .executes(this::status)
                .then(Commands.literal("status").executes(this::status))
                .then(Commands.literal("start").executes(this::start))
                .then(Commands.literal("stop").executes(this::stop))
                .then(Commands.literal("restart").executes(this::restart)))
            .build(),
        "Neonaic 桥接管理",
        List.of());
  }

  private int status(CommandContext<CommandSourceStack> ctx) {
    CommandSender sender = ctx.getSource().getSender();
    for (String line : subsystem.statusLines()) {
      NeonaicText.send(sender, NeonaicText.of(line));
    }
    return 1;
  }

  /** /neonaic bridge start —— 开始监听 */
  private int start(CommandContext<CommandSourceStack> ctx) {
    CommandSender sender = ctx.getSource().getSender();
    if (subsystem.isConnectionRunning()) {
      NeonaicText.send(sender, NeonaicText.of("&e监听已处于建立状态，无需重复建立。"));
      return 1;
    }
    boolean ok = subsystem.startConnection();
    NeonaicText.send(sender, NeonaicText.of(ok
        ? "&a已开始监听（UDS），等待 Neonaic 接入。"
        : "&c建立监听失败，请查看控制台日志（检查套接字路径/权限）。"));
    return ok ? 1 : 0;
  }

  /** /neonaic bridge stop —— 断开监听并释放套接字 */
  private int stop(CommandContext<CommandSourceStack> ctx) {
    CommandSender sender = ctx.getSource().getSender();
    if (!subsystem.isConnectionRunning()) {
      NeonaicText.send(sender, NeonaicText.of("&e监听本就未建立。"));
      return 1;
    }
    subsystem.stopConnection();
    NeonaicText.send(sender, NeonaicText.of("&a已停止监听并释放套接字。"));
    return 1;
  }

  /** /neonaic bridge restart —— 重启监听 */
  private int restart(CommandContext<CommandSourceStack> ctx) {
    CommandSender sender = ctx.getSource().getSender();
    boolean ok = subsystem.restartConnection();
    NeonaicText.send(sender, NeonaicText.of(ok
        ? "&a已重启监听（UDS）。"
        : "&c重启监听失败，请查看控制台日志。"));
    return ok ? 1 : 0;
  }
}
