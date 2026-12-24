package com.github.streackmc.Joyous.Neonaic.chat;

import java.util.List;

import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;

import com.github.streackmc.Joyous.Neonaic.NeonaicConfig;
import com.github.streackmc.Joyous.Neonaic.NeonaicSubsystem;

/**
 * 玩家加入 / 退出消息推送（经 Neonaic 桥发出）。
 * <p>
 * 配置在 {@code models/Neonaic.yml} 的 {@code join-quit-push} 段：
 * 事件发生时按模板构造消息，通过 {@code chat.publish} 以服务器自身身份
 * （固定 {@code sender.uuid / sender.name}，不是加入或退出的玩家）交给 Neonaic，
 * 再由 Neonaic 侧决定是否转发到其他聊天平台。
 * <p>
 * 隐身过滤由 {@code join-quit-push.filter-vanished} 独立开关控制（缺省开）：
 * 开启时 {@code vanished} 玩家既不触发推送，也不计入 {@code %online%}。
 *
 * @since 0.4.3
 */
public final class JoinQuitPush {

  private final NeonaicSubsystem subsystem;

  public JoinQuitPush(NeonaicSubsystem subsystem) {
    this.subsystem = subsystem;
  }

  // ──────────────────────────────────────────────
  // 事件入口（由 JoinQuitPushListener 转发）
  // ──────────────────────────────────────────────

  /** 玩家加入：按 {@code join.messages} 逐条构造并推送 */
  public void onJoin(Player player) {
    handle("join", player, null);
  }

  /** 玩家退出：按 {@code quit.messages} 逐条构造并推送 */
  public void onQuit(Player player) {
    handle("quit", player, player);
  }

  private void handle(String kind, Player player, @Nullable Player excludeSelf) {
    NeonaicConfig cfg = subsystem.config();
    if (cfg == null || !cfg.joinQuitPushEnabled()) {
      return;
    }
    if (!cfg.joinQuitEventEnabled(kind)) {
      return;
    }
    boolean filterVanished = cfg.joinQuitFilterVanished();
    if (filterVanished && isVanished(player)) {
      return;
    }
    List<String> templates = cfg.joinQuitMessages(kind);
    if (templates.isEmpty()) {
      return;
    }
    ChatBridge chat = subsystem.chatBridge();
    if (chat == null) {
      return;
    }

    int online = onlineCount(excludeSelf, filterVanished);
    int max = Bukkit.getMaxPlayers();
    for (String template : templates) {
      String text = template
          .replace("%player%", player.getName())
          .replace("%online%", Integer.toString(online))
          .replace("%max%", Integer.toString(max));
      if (text.isBlank()) {
        continue;
      }
      chat.pushAsServer(cfg.joinQuitSenderUuid(), cfg.joinQuitSenderName(), text);
    }
  }

  // ──────────────────────────────────────────────
  // 隐身判定与在线人数（口径同 WebStatusAPI）
  // ──────────────────────────────────────────────

  /**
   * 该玩家是否隐身。
   * <p>
   * 取 {@code vanished} metadata（与 {@code WebStatusAPI} 同一判定）：任一条为 true 即视为隐身。
   */
  public static boolean isVanished(Player player) {
    for (MetadataValue meta : player.getMetadata("vanished")) {
      if (meta.asBoolean()) {
        return true;
      }
    }
    return false;
  }

  /**
   * 当前在线玩家数。
   *
   * @param exclude        不为空时不计该玩家（退出事件里排除退出者本人）
   * @param filterVanished 是否跳过隐身玩家（与本次推送的过滤开关保持一致）
   * @return 在线人数
   */
  public static int onlineCount(@Nullable Player exclude, boolean filterVanished) {
    int count = 0;
    for (Player online : Bukkit.getOnlinePlayers()) {
      if (online == exclude) {
        continue;
      }
      if (filterVanished && isVanished(online)) {
        continue;
      }
      count++;
    }
    return count;
  }
}
