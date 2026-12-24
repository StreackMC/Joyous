package com.github.streackmc.Joyous.Neonaic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.json.simple.JSONObject;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.JStatusAPI.JStatusAPIMain;
import com.github.streackmc.Joyous.JStatusAPI.WebStatusAPI;
import com.github.streackmc.Joyous.Neonaic.bridge.BridgeException;
import com.github.streackmc.Joyous.Neonaic.bridge.BridgeProtocol;
import com.github.streackmc.Joyous.Neonaic.bridge.NeonaicBridge;
import com.github.streackmc.Joyous.Neonaic.chat.AskCommand;
import com.github.streackmc.Joyous.Neonaic.chat.ChatBridge;
import com.github.streackmc.Joyous.Neonaic.chat.ChatListener;
import com.github.streackmc.Joyous.Neonaic.chat.JoinQuitPush;
import com.github.streackmc.Joyous.Neonaic.chat.JoinQuitPushListener;
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.Joyous.utils.model_abstract.JoyousModel;
import com.github.streackmc.StreackLib.types.SConfig;

/**
 * Neonaic 模块（组合根）。
 * <p>
 * V3 把本插件定位为「聊天平台」：建立 UDS 监听、注册本端对外方法
 * （{@code chat.toMc} / {@code status.query}）、注册聊天监听与占位符、注册管理命令。
 * 命令解析、AI 判定与身份识别均不在本侧。
 *
 * @since 0.3.0
 */
public class NeonaicSubsystem extends JoyousModel {

  public String MODEL_NAME() {
    return "Neonaic";
  }

  private NeonaicConfig config;
  private NeonaicBridge bridge;
  private ChatBridge chatBridge;
  private ChatListener chatListener;
  private NeonaicPHAPI phapi;

  private volatile String peerName = "";
  private volatile String peerSubname = "";

  /** 监听是否处于「已建立」状态（与模块是否启用解耦） */
  private volatile boolean connectionRunning = false;

  /** 当前实例（模块启用期间非 null），供公开 API / 命令访问 */
  private static volatile NeonaicSubsystem INSTANCE;

  /** 获取当前实例；模块未启用时为 null */
  public static NeonaicSubsystem get() {
    return INSTANCE;
  }

  @Override
  public void onEnable() throws Exception {
    // 1. 释放并载入配置
    Joyous.requireFileAndCheck(NeonaicConfig.CONF_FILE, NeonaicConfig.CONF_FILE, null);
    Path confPath = Joyous.dataPath.toPath().resolve(NeonaicConfig.CONF_FILE);
    SConfig conf = new SConfig(confPath.toFile(), "yml");
    conf.setAutoReload(true);
    this.config = new NeonaicConfig(conf);

    // 2. 构建传输桥接（此时**不**开始监听）
    this.bridge = new NeonaicBridge(new NeonaicBridge.Config(
        Path.of(config.udsPath()),
        "Joyous",
        config.subname(),
        Joyous.getVersion(),
        config.handshakeTimeout(),
        config.requestTimeout(),
        config.heartbeat()));

    // 3. 注册本端对外提供的方法（V3 只有聊天与可选状态查询）
    bridge.registerMethod(BridgeProtocol.Methods.CHAT_TO_MC, this::onChatToMc);
    bridge.registerMethod(BridgeProtocol.Methods.STATUS_QUERY, this::onStatusQuery);
    bridge.setPeerListener(peer -> {
      peerName = str(peer.get("name"));
      peerSubname = str(peer.get("subname"));
      jlogger.info("[Neonaic] 对端已就绪：%s / %s", peerName, peerSubname);
    }, () -> {
      jlogger.info("[Neonaic] 对端连接已断开，本端继续保持监听，等待对端重连");
      peerName = "";
      peerSubname = "";
    });

    // 4. 业务对象（监听器/占位符/命令随模块启用即就绪，与连接状态无关）
    this.chatBridge = new ChatBridge(config, bridge, this::resolvedName, this::resolvedSubname);
    this.chatListener = new ChatListener(chatBridge);

    // 5. 监听聊天与加入/退出推送
    Bukkit.getPluginManager().registerEvents(chatListener, Joyous.plugin);
    Bukkit.getPluginManager().registerEvents(
        new JoinQuitPushListener(new JoinQuitPush(this)), Joyous.plugin);

    // 6. 占位符
    this.phapi = new NeonaicPHAPI(this::resolvedName, this::resolvedSubname);
    if (Joyous.PlaceholderService != null && Joyous.PlaceholderService.available) {
      Joyous.PlaceholderService.registerParser(phapi);
    }

    // 7. 命令
    new NeonaicCommand(this).register();
    if (config.askEnabled()) {
      new AskCommand(this).register();
    }

    INSTANCE = this;

    // 8. 是否自动开始监听，由配置决定；缺省 false（交由 API / 命令掌控）
    if (config.autoConnect()) {
      if (!startConnection()) {
        jlogger.warn("[Neonaic] auto-connect 已开启，但监听建立失败，请检查配置或稍后手动 /neonaic bridge start");
      }
    } else {
      jlogger.info("[Neonaic] 模块已启用（未自动监听）。请用 /neonaic bridge start 或公开 API 开始监听");
    }

    jlogger.info("[Neonaic] 模块已启用：协议 V3 / UDS，Bot 名 %s", resolvedName());
  }

  @Override
  public void onDisable() throws Exception {
    INSTANCE = null;
    stopConnection(); // 仅做资源清理（关闭套接字），不代表「生命周期负责连接」
    if (phapi != null && Joyous.PlaceholderService != null) {
      Joyous.PlaceholderService.unregisiterParser(phapi);
    }
    jlogger.info("[Neonaic] 模块已禁用");
  }

  // ====================================================================
  // 公开 API：监听的开始与结束（不由插件生命周期管理）
  // ====================================================================

  /**
   * 开始监听。
   * <p>
   * V3 只走 UDS：创建并开始监听套接字，等待 Neonaic 拨入并握手。幂等。
   *
   * @return 是否已处于监听态（已监听时返回 true；失败返回 false 并已记录日志）
   */
  public boolean startConnection() {
    synchronized (this) {
      if (bridge == null) {
        jlogger.warn("[Neonaic] 模块尚未启用，无法开始监听");
        return false;
      }
      if (connectionRunning) return true;
      try {
        bridge.start();
        connectionRunning = true;
        jlogger.info("[Neonaic] 已开始监听（UDS）");
        return true;
      } catch (Exception e) {
        jlogger.error("[Neonaic] 建立监听失败：%s", e.getLocalizedMessage(), e);
        connectionRunning = false;
        return false;
      }
    }
  }

  /** 断开监听（关闭套接字、结束会话、释放调度器）。幂等。 */
  public synchronized void stopConnection() {
    if (!connectionRunning && bridge == null) return;
    if (bridge != null) {
      bridge.stop();
    }
    connectionRunning = false;
    jlogger.info("[Neonaic] 监听已停止");
  }

  /**
   * 重启监听：先断开再建立（等价于 {@code stopConnection()} + {@code startConnection()}）。
   *
   * @return 是否最终处于监听态
   */
  public boolean restartConnection() {
    stopConnection();
    return startConnection();
  }

  /** 监听是否处于「已建立」状态（UDS 为已监听） */
  public boolean isConnectionRunning() {
    return connectionRunning;
  }

  /** UDS 链路是否已完成握手、可收发业务帧 */
  public boolean isPeerReady() {
    return bridge != null && bridge.udsReady();
  }

  // ---- 供命令层使用 ----

  public String botName() {
    return resolvedName();
  }

  public String botSubname() {
    return resolvedSubname();
  }

  /** 聊天桥实例（模块启用期间非 null） */
  public ChatBridge chatBridge() {
    return chatBridge;
  }

  /**
   * {@code /ask} 用来触发 Neonaic 的 @ 名。
   * <p>
   * 优先级：配置 {@code ask.mention} → 对端握手带来的 Bot 名（最可靠）→
   * 配置 {@code name} → 对端副名 → 配置 {@code subname}；都没有则返回空串。
   */
  public String askMention() {
    if (config != null && hasText(config.askMention())) return config.askMention().trim();
    if (hasText(peerName)) return peerName.trim();
    if (config != null && hasText(config.name())) return config.name().trim();
    if (hasText(peerSubname)) return peerSubname.trim();
    if (config != null && hasText(config.subname())) return config.subname().trim();
    return "";
  }

  /** 模块配置（只读访问，供命令层读取命令名/别名等） */
  public NeonaicConfig config() {
    return config;
  }

  public List<String> statusLines() {
    List<String> lines = new ArrayList<>();
    lines.add("&6Neonaic 桥接状态（协议 V3）：");
    if (config == null || bridge == null) {
      lines.add("&7· 模块未启用");
      return lines;
    }
    lines.add("&7· 传输：&fUDS &7(自动监听：&f" + config.autoConnect() + "&7)");
    lines.add("&7· 监听状态：&f" + (connectionRunning ? "&a已监听" : "&c未监听")
        + " &7(会话就绪：&f" + (isPeerReady() ? "&a是" : "&c否") + "&7)");
    lines.add("&7· UDS 路径：&f" + bridge.udsPath());
    Map<String, Object> peer = bridge.peer();
    if (peer != null) {
      lines.add("&7· 对端：&f" + str(peer.get("name")) + " &7v&f" + str(peer.get("version"))
          + " &7能力：&f" + String.valueOf(peer.get("capabilities")));
    } else {
      lines.add("&7· 对端：&c未连接");
    }
    lines.add("&7· Bot 名：&f" + resolvedName() + " &7副名：&f" + resolvedSubname());
    if (config.joinQuitPushEnabled()) {
      lines.add("&7· 加入/退出推送：&a开 &7(发送者：&f" + config.joinQuitSenderName()
          + "&7，隐身过滤：&f" + (config.joinQuitFilterVanished() ? "开" : "关") + "&7)");
    }
    if (config.askEnabled()) {
      String mention = askMention();
      lines.add("&7· 私聊提问：&f/" + config.askCommand() + " &7(@ 名：&f"
          + (mention.isBlank() ? "&c未确定" : mention) + "&7)");
    }
    return lines;
  }

  // ---- 本端对外方法实现 ----

  private Map<String, Object> onStatusQuery(Map<String, Object> payload) {
    // 桥接调用没有 HTTP 请求参数，直接采用配置的默认过滤口径
    JSONObject data = WebStatusAPI.buildServerStatusData(JStatusAPIMain.CONF.filterVanished());
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("ok", true);
    result.put("data", data);
    return result;
  }

  /** {@code chat.toMc}（Neonaic → 本端）：把一条统一消息渲染进 MC */
  private Map<String, Object> onChatToMc(Map<String, Object> payload) {
    ChatBridge cb = this.chatBridge;
    if (cb == null) {
      throw new BridgeException(BridgeProtocol.Errors.INTERNAL_ERROR, "聊天桥未就绪");
    }
    return cb.toMc(payload);
  }

  // ---- 内部辅助 ----

  private String resolvedName() {
    String configured = config != null ? config.name() : "";
    if (hasText(configured)) return configured;
    if (hasText(peerName)) return peerName;
    return "Neonaic";
  }

  private String resolvedSubname() {
    String configured = config != null ? config.subname() : "";
    if (hasText(configured)) return configured;
    return peerSubname != null ? peerSubname : "";
  }

  private static boolean hasText(String s) {
    return s != null && !s.isBlank();
  }

  private static String str(Object o) {
    return o == null ? "" : String.valueOf(o);
  }
}
