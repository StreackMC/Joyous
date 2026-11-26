package com.github.streackmc.Joyous.Neonaic.chat;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 聊天捕获：把玩家的每一条聊天原样交给 {@link ChatBridge}。
 * <p>
 * V3 把「该不该回话」的判定全部交给 Neonaic 内核，本端不再做 @ 命中、
 * 随机插话或命令解析。MC 指令（{@code /give} 等）由服务端消费，
 * 不会进入 {@link AsyncChatEvent}，因此这里天然只处理聊天。
 *
 * @since 0.3.0
 */
public class ChatListener implements Listener {

  private final ChatBridge chat;

  public ChatListener(ChatBridge chat) {
    this.chat = chat;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onChat(AsyncChatEvent event) {
    Player player = event.getPlayer();
    String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
    if (plain.isBlank()) return;
    chat.publishFromMc(player, plain);
  }
}
