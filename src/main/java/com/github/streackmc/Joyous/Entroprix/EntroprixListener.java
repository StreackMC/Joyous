package com.github.streackmc.Joyous.Entroprix;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * 抽卡结果的上线补发
 * <p>
 * 搜索弹窗在中途断线 / 关服 / 崩溃时会把物品留在待发放存档里，
 * 这里在玩家上线（且其他插件都处理完之后）把记录补发出去。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class EntroprixListener implements Listener {

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {
    PendingRewards.deliver(event.getPlayer());
  }
}
