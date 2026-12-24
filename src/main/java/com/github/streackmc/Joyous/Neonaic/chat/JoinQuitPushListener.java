package com.github.streackmc.Joyous.Neonaic.chat;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 监听玩家加入 / 退出，转发给 {@link JoinQuitPush}。
 * <p>
 * 用 {@code MONITOR} 优先级取事件现场状态（让其他插件的隐身处理先完成），
 * 不改动原版加入/退出提示，也不拦截事件。
 *
 * @since 0.4.3
 */
public class JoinQuitPushListener implements Listener {

  private final JoinQuitPush push;

  public JoinQuitPushListener(JoinQuitPush push) {
    this.push = push;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onJoin(PlayerJoinEvent event) {
    push.onJoin(event.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onQuit(PlayerQuitEvent event) {
    push.onQuit(event.getPlayer());
  }
}
