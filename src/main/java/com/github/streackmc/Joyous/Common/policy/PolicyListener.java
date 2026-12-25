package com.github.streackmc.Joyous.Common.policy;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Common.CommonMain;

/**
 * 玩家上线时检查协议阅读状态
 * <p>
 * 只负责触发，不判断是否已同意——{@link PolicyHelper#prompt(Player)} 里会查。
 * 延后 1 tick 是为了让其它「加入时开界面」的插件先执行，协议框通过
 * {@code INSTANT} 保证弹在任何已有界面之上，不会互相打架。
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
    Bukkit.getScheduler().runTaskLater(
      Joyous.plugin, () -> PolicyHelper.prompt(player),
      CommonMain.conf.getLong("policyhelper.retry-every", 600L)
    );
  }
}
