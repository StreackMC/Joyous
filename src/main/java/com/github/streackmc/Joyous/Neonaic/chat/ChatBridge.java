package com.github.streackmc.Joyous.Neonaic.chat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Neonaic.NeonaicConfig;
import com.github.streackmc.Joyous.Neonaic.bridge.NeonaicBridge;
import com.github.streackmc.Joyous.utils.jlogger;

import net.kyori.adventure.text.Component;

/**
 * V3 聊天桥：本端只做两件事。
 * <ul>
 *   <li>{@code chat.publish} —— 把玩家聊天原样交给 Neonaic 内核，收到 {@code reply} 后渲染；</li>
 *   <li>{@code chat.toMc} —— 把内核发来的消息渲染进 MC（公屏或私聊）；</li>
 *   <li>{@code /ask} —— 与公屏 {@code @Bot} 等效，但回复只回给提问者。</li>
 * </ul>
 * 消息里的换行会拆成多条聊天消息逐行发送（MC 聊天一条只占一行，
 * 文本中的 {@code \n} 不会自行换行）。
 * 命令解析、AI 判定与身份识别全部在 Neonaic 侧完成，本端不预判「该不该回话」。
 *
 * @since 0.4.1
 */
public class ChatBridge {

  private final NeonaicConfig config;
  private final NeonaicBridge bridge;
  private final Supplier<String> name;
  private final Supplier<String> subname;

  public ChatBridge(NeonaicConfig config, NeonaicBridge bridge,
      Supplier<String> name, Supplier<String> subname) {
    this.config = config;
    this.bridge = bridge;
    this.name = name;
    this.subname = subname;
  }

  // ---- from-mc：chat.publish ----

  /**
   * 把一条玩家聊天交给内核。
   * <p>
   * 只发聊天（MC 命令已被服务端消费），不解析前缀、不判断 @；
   * 应答里的 {@code reply} 非空才渲染，{@code null} 表示什么都不显示。
   */
  public void publishFromMc(Player player, String plainMessage) {
    publish(player, plainMessage, this::broadcastToAll);
  }

  /**
   * 私聊提问：等价于在公屏 {@code @Bot 问题}，但回复只发给提问者。
   * <p>
   * Neonaic 只认 {@code @} 命中，所以这里显式拼上 {@code @mention}；
   * 回执（及其换行）由本端渲染给 {@code player} 一人。
   *
   * @param mention 触发 Neonaic 的 @ 名（不能为空）
   */
  public void ask(Player player, String mention, String question) {
    publish(player, "@" + mention + " " + question, reply -> sendTo(player, reply));
  }

  /**
   * 以服务器自身身份向 Neonaic 推送一条消息（{@code chat.publish}）。
   * <p>
   * 与玩家聊天不同：{@code sender} 使用固定的服务器身份而非某个玩家，
   * 不消费应答里的 {@code reply}，也不在本端 MC 渲染；是否转发到其他聊天平台
   * 由 Neonaic 侧的规则（如 chatsync）决定。
   */
  public void pushAsServer(String senderUuid, String senderName, String text) {
    if (text == null || text.isBlank()) return;
    if (!bridge.udsReady()) return; // 未握手时直接丢弃；Neonaic 会自行重拨

    Map<String, Object> payload = new LinkedHashMap<>();
    Map<String, Object> sender = new LinkedHashMap<>();
    sender.put("uuid", senderUuid);
    sender.put("name", senderName);
    payload.put("sender", sender);
    payload.put("message", text);
    payload.put("channel", "global");
    payload.put("ts", System.currentTimeMillis());

    bridge.chatPublish(payload).whenComplete((resp, err) -> {
      if (err != null) {
        jlogger.debug("[Neonaic] 服务器消息推送失败：%s", err.getLocalizedMessage());
      }
    });
  }

  /** 发出 {@code chat.publish}，应答文本交给 {@code replySink} 渲染 */
  private void publish(Player player, String text, Consumer<String> replySink) {
    if (!bridge.udsReady()) return; // 未握手时直接丢弃；Neonaic 会自行重拨

    Map<String, Object> payload = new LinkedHashMap<>();
    Map<String, Object> sender = new LinkedHashMap<>();
    sender.put("uuid", player.getUniqueId().toString());
    sender.put("name", player.getName());
    payload.put("sender", sender);
    payload.put("message", text);
    payload.put("channel", "global");
    payload.put("ts", System.currentTimeMillis());

    bridge.chatPublish(payload).whenComplete((resp, err) -> {
      if (err != null) {
        jlogger.debug("[Neonaic] chat.publish 失败：%s", err.getLocalizedMessage());
        return;
      }
      if (resp == null) return;

      Object replyObj = resp.get("reply");
      if (replyObj == null) return; // null = 不要显示任何东西
      String reply = String.valueOf(replyObj);
      if (reply.isBlank()) return;

      replySink.accept(reply);
    });
  }

  // ---- to-mc：chat.toMc ----

  /** 处理 Neonaic 的 {@code chat.toMc} 请求 */
  public Map<String, Object> toMc(Map<String, Object> payload) {
    Map<String, Object> result = new LinkedHashMap<>();
    String message = str(payload.get("message"), "");
    String visibility = str(payload.get("visibility"), "public");
    if (message.isBlank()) {
      result.put("rendered", false);
      return result;
    }

    Map<String, Object> target = asMap(payload.get("target"));
    boolean isPrivate = "private".equalsIgnoreCase(visibility)
        && target != null && "user".equalsIgnoreCase(str(target.get("kind"), "user"));

    if (isPrivate) {
      Player receiver = resolvePlayer(target);
      if (receiver == null) {
        // 玩家离线：收到了但没能渲染，不是协议错误
        result.put("rendered", false);
        result.put("visibility", "private");
        return result;
      }
      sendTo(receiver, message);
      result.put("rendered", true);
      result.put("visibility", "private");
      return result;
    }

    broadcastToAll(message);
    result.put("rendered", true);
    result.put("visibility", "public");
    return result;
  }

  // ---- 渲染出口（按行发送：MC 聊天一行一条消息） ----

  /** 公屏逐行广播（{@code public-*} 格式） */
  private void broadcastToAll(String text) {
    String botName = name.get();
    String botSub = subname.get();
    schedule(() -> {
      for (Component line : ChatMessageRenderer.renderLines(null, config.publicMsg(), text,
          botName, botSub, "", "", config.publicCover(),
          config.publicClickCmd(), config.publicClickArg())) {
        Bukkit.broadcast(line);
      }
    });
  }

  /** 只发给一名玩家（{@code private-*} 格式）；玩家离线则丢弃 */
  private void sendTo(Player receiver, String text) {
    String botName = name.get();
    String botSub = subname.get();
    schedule(() -> {
      if (!receiver.isOnline()) return;
      for (Component line : ChatMessageRenderer.renderLines(receiver, config.privateMsg(), text,
          botName, botSub, "", "", config.privateCover(),
          config.privateClickCmd(), config.privateClickArg())) {
        receiver.sendMessage(line);
      }
    });
  }

  // ---- 内部 ----

  /** 把 {@code target} 解析为在线玩家：优先 UUID，其次按名字 */
  private static Player resolvePlayer(Map<String, Object> target) {
    if (target == null) return null;
    String id = str(target.get("id"), "");
    if (id.isBlank()) return null;
    try {
      Player byUuid = Bukkit.getPlayer(UUID.fromString(id));
      if (byUuid != null) return byUuid;
    } catch (IllegalArgumentException ignored) {
      // 不是 UUID，退化为按名字查找
    }
    return Bukkit.getPlayerExact(id);
  }

  private static void schedule(Runnable task) {
    if (!Joyous.plugin.isEnabled()) return;
    Bukkit.getScheduler().runTask(Joyous.plugin, task);
  }

  private static String str(Object o, String def) {
    if (o == null) return def;
    String s = String.valueOf(o);
    return s.isBlank() ? def : s;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asMap(Object o) {
    return (o instanceof Map<?, ?> m) ? (Map<String, Object>) m : null;
  }
}
