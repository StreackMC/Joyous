package com.github.streackmc.Joyous.Common.policy;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.github.streackmc.Joyous.Joyous;

/**
 * 玩家上线时检查协议阅读状态
 * <p>
 * 只负责触发，不判断是否已同意——{@link PolicyHelper#prompt(Player)} 里会查。
 * 上线延后 1 tick 尝试弹窗（让其它「加入时开界面」的插件先执行，协议框用 {@code INSTANT}
 * 弹在任何已有界面之上）；若此刻玩家还没通过登录插件验证（例如 AuthMe 会取消未登录玩家的
 * {@code InventoryOpenEvent}），{@link PolicyPage} 会安静地收起本次弹窗并登记「等待移动」，
 * 等玩家登录后第一次真正移动再补弹——既不在进服瞬间挡住聊天栏，也不绑定某个具体登录插件。
 * <p>
 * 移动监听的开销：没有待补弹玩家时，每个 {@link PlayerMoveEvent} 只做一次空集合判断就返回；
 * 有待补弹玩家时才查一次 UUID 并比较坐标（只转视角、坐标没变的移动不算）。
 *
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
public final class PolicyListener implements Listener {

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {
    if (!PolicyHelper.enabled()) {
      return;
    }
    Player player = event.getPlayer();
    Bukkit.getScheduler().runTaskLater(Joyous.plugin, () -> PolicyHelper.prompt(player), 1L);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {
    if (!PolicyHelper.hasAwaitingMove()) {
      return;
    }
    Player player = event.getPlayer();
    if (!PolicyHelper.isAwaitingMove(player.getUniqueId())) {
      return;
    }
    Location from = event.getFrom();
    Location to = event.getTo();
    if (to == null) {
      return;
    }
    if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) {
      return; // 只转头不算移动
    }
    PolicyHelper.promptOnMove(player);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onQuit(PlayerQuitEvent event) {
    PolicyHelper.forget(event.getPlayer().getUniqueId());
  }
}
