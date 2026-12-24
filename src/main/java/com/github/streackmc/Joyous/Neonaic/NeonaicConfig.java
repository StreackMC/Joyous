package com.github.streackmc.Joyous.Neonaic;

import java.util.ArrayList;
import java.util.List;

import com.github.streackmc.StreackLib.types.SConfig;

/**
 * Neonaic 模块配置读取（{@code models/Neonaic.yml}）。
 * <p>
 * V3 起本端只做「聊天平台」：配置只剩 Bot 展示名、UDS 连接与聊天渲染格式。
 * 本类只做「读值 + 归一化」，不产生副作用；配置支持热重载（每次调用重新读值）。
 *
 * @since 0.3.0
 */
public class NeonaicConfig {

  /** 模型配置文件相对数据目录的路径 */
  public static final String CONF_FILE = "models/Neonaic.yml";

  private final SConfig conf;

  public NeonaicConfig(SConfig conf) {
    this.conf = conf;
  }

  // ---- Bot 展示名（配置为空则回退到对端握手帧） ----

  public String name() {
    return conf.getString("name", "");
  }

  public String subname() {
    return conf.getString("subname", "");
  }

  // ---- 聊天渲染格式 ----

  public String publicMsg() {
    return conf.getString("public-msg", "[name]→ [msg]");
  }

  public String publicCover() {
    return conf.getString("public-cover", "");
  }

  public String publicClickCmd() {
    return conf.getString("public-click.cmd", "none");
  }

  public String publicClickArg() {
    return conf.getString("public-click.arg", "");
  }

  public String privateMsg() {
    return conf.getString("private-msg", "Private: [name]→ [msg]");
  }

  public String privateCover() {
    return conf.getString("private-cover", "");
  }

  public String privateClickCmd() {
    return conf.getString("private-click.cmd", "none");
  }

  public String privateClickArg() {
    return conf.getString("private-click.arg", "");
  }

  // ---- 私聊提问（/ask） ----

  /** 是否注册 {@code /ask}（等价于公屏 @Bot，但回复只给自己） */
  public boolean askEnabled() {
    return conf.getBoolean("ask.enabled", true);
  }

  /** 命令名（不含斜杠），非法时调用方回退到 {@code ask} */
  public String askCommand() {
    return conf.getString("ask.command", "ask");
  }

  /** 触发 Neonaic 的 @ 名；留空则依次取对端 Bot 名 / name / subname */
  public String askMention() {
    return conf.getString("ask.mention", "");
  }

  // ---- 玩家加入 / 退出推送 ----

  /** 是否启用加入/退出推送（经 {@code chat.publish} 发给 Neonaic） */
  public boolean joinQuitPushEnabled() {
    return conf.getBoolean("join-quit-push.enabled", false);
  }

  /** 服务器自身身份的 UUID（以服务器身份发送时的 {@code sender.uuid}） */
  public String joinQuitSenderUuid() {
    String v = conf.getString("join-quit-push.sender.uuid", "");
    return v == null || v.isBlank() ? "00000000-0000-0000-0000-000000000000" : v.trim();
  }

  /** 服务器自身身份的展示名（以服务器身份发送时的 {@code sender.name}） */
  public String joinQuitSenderName() {
    String v = conf.getString("join-quit-push.sender.name", "");
    return v == null || v.isBlank() ? "服务器" : v.trim();
  }

  /** 某一类事件（{@code join} / {@code quit}）是否推送 */
  public boolean joinQuitEventEnabled(String kind) {
    return conf.getBoolean("join-quit-push." + kind + ".enabled", true);
  }

  /**
   * 加入/退出推送是否过滤隐身玩家。
   * <p>
   * 开启时隐身玩家（{@code vanished}）不推送、也不计入 {@code %online%}；
   * 关闭后按普通玩家处理。缺省 true。
   */
  public boolean joinQuitFilterVanished() {
    return conf.getBoolean("join-quit-push.filter-vanished", true);
  }

  /**
   * 读取某一类事件的模板列表。
   * <p>
   * {@code messages} 可写成列表，也可写成单个字符串；空行会被忽略。
   */
  public List<String> joinQuitMessages(String kind) {
    Object raw = conf.getSection("join-quit-push." + kind).get("messages");
    List<String> out = new ArrayList<>();
    if (raw instanceof List<?> list) {
      for (Object row : list) {
        if (row == null) continue;
        String text = String.valueOf(row);
        if (!text.isBlank()) out.add(text);
      }
    } else if (raw != null) {
      String text = String.valueOf(raw);
      if (!text.isBlank()) out.add(text);
    }
    return out;
  }

  // ---- 通信（UDS） ----

  /** UDS 套接字路径（本端创建并监听，Neonaic 主动拨入） */
  public String udsPath() {
    return conf.getString("connect.uds.path", "/tmp/neonai-joyous.sock");
  }

  /**
   * 是否在模块启用时自动开始监听。
   * <p>
   * 缺省 {@code false}：监听的开始/结束由公开 API 与 {@code /neonaic} 命令掌控。
   */
  public boolean autoConnect() {
    return conf.getBoolean("connect.auto-connect", false);
  }

  public long handshakeTimeout() {
    return conf.getLong("connect.timeout.handshake", 5000L);
  }

  /** 单次请求超时；AI 生成可能很慢，缺省 60s（V3 §5.3） */
  public long requestTimeout() {
    return conf.getLong("connect.timeout.request", 60000L);
  }

  public long heartbeat() {
    return conf.getLong("connect.timeout.heartbeat", 30000L);
  }
}
