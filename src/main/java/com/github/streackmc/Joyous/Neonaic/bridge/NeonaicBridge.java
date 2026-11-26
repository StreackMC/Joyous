package com.github.streackmc.Joyous.Neonaic.bridge;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.github.streackmc.Joyous.utils.jlogger;

/**
 * 桥接门面（组合根）：V3 起只走 UDS。
 * <p>
 * 本类把「本端自述」「对外方法注册」与「出站调用」收拢到一处：
 * UDS 下 Joyous 负责监听，Neonaic 主动拨入并握手。
 * <p>
 * 与游戏侧的接口：
 * <ul>
 *   <li>启动前用 {@link #registerMethod} 注册本端对外提供的方法（{@code chat.toMc} / {@code status.query}）；</li>
 *   <li>用 {@link #setPeerListener} 订阅对端握手就绪/断开，用于解析 Bot 展示名；</li>
 *   <li>用 {@link #chatPublish} 发起出站调用。</li>
 * </ul>
 *
 * @since 0.3.0
 */
public class NeonaicBridge {

  /** 传输配置（V3 只有 UDS） */
  public record Config(
      Path udsPath,
      String selfName,
      String selfSubname,
      String selfVersion,
      long handshakeTimeoutMs,
      long requestTimeoutMs,
      long heartbeatMs) {
  }

  private final Config config;
  private final Map<String, BridgeSession.MethodHandler> methods = new LinkedHashMap<>();
  private final AtomicInteger threadSeq = new AtomicInteger();

  private volatile ScheduledExecutorService scheduler;
  private volatile UdsServer udsServer;
  private volatile BridgeSession activeSession;
  private volatile Map<String, Object> peer;
  private volatile boolean running;

  private volatile Consumer<Map<String, Object>> onPeerReady;
  private volatile Runnable onPeerClosed;

  public NeonaicBridge(Config config) {
    this.config = config;
  }

  // ---- 装配（启动前调用） ----

  /** 注册本端对 Neonaic 提供的方法（可在每次 {@link #start()} 之前随时调用，会作用于后续所有会话） */
  public void registerMethod(String name, BridgeSession.MethodHandler handler) {
    methods.put(name, handler);
  }

  /** 订阅对端握手就绪（参数为对端信息）与断开 */
  public void setPeerListener(Consumer<Map<String, Object>> peerReady, Runnable peerClosed) {
    this.onPeerReady = peerReady;
    this.onPeerClosed = peerClosed;
  }

  // ---- 连接生命周期（可反复调用） ----

  /**
   * 建立连接：创建并开始监听 UDS 套接字，等待 Neonaic 拨入。
   * 幂等：已处于连接态时直接返回。
   *
   * @throws IOException UDS 绑定失败或平台不支持
   */
  public synchronized void start() throws IOException {
    if (running) return;
    if (!UdsServer.isSupported()) {
      throw new IOException("当前平台不支持 AF_UNIX/UDS；Joyous V3 仅支持 UDS");
    }

    this.scheduler = Executors.newScheduledThreadPool(2, r -> {
      Thread t = new Thread(r, "Joyous-Neonaic-Bridge-" + threadSeq.incrementAndGet());
      t.setDaemon(true);
      return t;
    });
    this.running = true;

    try {
      UdsServer server = new UdsServer(config.udsPath(), this::createSession);
      server.start();
      this.udsServer = server;
    } catch (IOException e) {
      // 半启动比不启动更糟：回滚干净再抛出
      running = false;
      ScheduledExecutorService s = this.scheduler;
      this.scheduler = null;
      if (s != null) s.shutdownNow();
      throw e;
    }
  }

  /**
   * 断开连接并释放资源。幂等：未连接时直接返回。
   * <p>
   * UDS 会关闭监听套接字并删除本端创建的套接字文件；处于 READY 的会话被正常关闭，
   * 未完成的请求以错误结清（见 {@code BridgeSession.transportClosed}）。
   */
  public synchronized void stop() {
    if (!running) return;
    this.running = false;

    UdsServer server = this.udsServer;
    this.udsServer = null;
    if (server != null) server.stop();

    BridgeSession session = this.activeSession;
    this.activeSession = null;
    if (session != null && session.state() != BridgeSession.State.CLOSED) {
      session.close("桥接已停止");
    }
    this.peer = null;

    ScheduledExecutorService s = this.scheduler;
    this.scheduler = null;
    if (s != null) s.shutdown();
  }

  /**
   * 断开后重新建立连接（等价于 {@code stop()} + {@code start()}）。
   *
   * @throws IOException UDS 绑定失败
   */
  public synchronized void restart() throws IOException {
    stop();
    start();
  }

  // ---- 状态 ----

  /** 是否处于「已建立连接」状态（UDS 为已监听） */
  public boolean running() {
    return running;
  }

  /** UDS 链路是否已完成握手、可收发业务帧 */
  public boolean udsReady() {
    BridgeSession s = activeSession;
    return s != null && s.ready();
  }

  public Map<String, Object> peer() {
    return peer;
  }

  public Path udsPath() {
    return config.udsPath();
  }

  // ---- 出站调用 ----

  /** {@code chat.publish}：把一条 MC 聊天交给 Neonaic 内核 */
  public CompletableFuture<Map<String, Object>> chatPublish(Map<String, Object> payload) {
    return outbound(BridgeProtocol.Methods.CHAT_PUBLISH, payload);
  }

  // ---- 内部 ----

  private BridgeSession createSession(Consumer<String> write, Consumer<String> teardown) {
    ScheduledExecutorService s = this.scheduler;
    if (s == null) throw new IllegalStateException("桥接尚未启动，无法建立会话");

    BridgeSession[] holder = new BridgeSession[1];
    BridgeSession.Listener listener = new BridgeSession.Listener() {
      @Override
      public void onReady(Map<String, Object> p) {
        activeSession = holder[0];
        peer = p;
        Consumer<Map<String, Object>> cb = onPeerReady;
        if (cb != null) {
          try {
            cb.accept(p);
          } catch (Exception e) {
            jlogger.warn("[NeonaicBridge] 对端就绪回调异常：%s", e.getLocalizedMessage(), e);
          }
        }
      }

      @Override
      public void onClosed(String reason) {
        if (activeSession == holder[0]) {
          activeSession = null;
          peer = null;
        }
        Runnable cb = onPeerClosed;
        if (cb != null) {
          try {
            cb.run();
          } catch (Exception e) {
            jlogger.warn("[NeonaicBridge] 对端断开回调异常：%s", e.getLocalizedMessage(), e);
          }
        }
      }

      @Override
      public void onError(Throwable error) {
        jlogger.debug("[NeonaicBridge] 会话错误：%s", error == null ? "null" : error.getLocalizedMessage());
      }

      @Override
      public void onEvent(Map<String, Object> frame) {
        jlogger.debug("[NeonaicBridge] 收到事件：%s", frame.get("method"));
      }
    };

    // V3：本端能处理 chat.toMc / status.query，并能发起 chat.publish
    BridgeSession.Self self = new BridgeSession.Self(
        config.selfName(),
        config.selfSubname(),
        config.selfVersion(),
        List.of(BridgeProtocol.Capabilities.CHAT_PUBLISH,
            BridgeProtocol.Capabilities.CHAT_TO_MC,
            BridgeProtocol.Capabilities.STATUS_QUERY));

    BridgeSession session = new BridgeSession(
        BridgeProtocol.Roles.JOYOUS,
        BridgeProtocol.Roles.NEONAI,
        self,
        write,
        teardown,
        true, // Joyous 作为 UDS 服务端：accept 后先发 hello
        config.handshakeTimeoutMs(),
        config.requestTimeoutMs(),
        config.heartbeatMs(),
        s,
        listener);

    for (Map.Entry<String, BridgeSession.MethodHandler> e : methods.entrySet()) {
      session.registerMethod(e.getKey(), e.getValue());
    }
    holder[0] = session;
    return session;
  }

  private CompletableFuture<Map<String, Object>> outbound(String method, Map<String, Object> payload) {
    BridgeSession session = activeSession;
    if (session != null && session.ready()) {
      return session.request(method, payload, config.requestTimeoutMs());
    }
    return failedFuture(notReady(method));
  }

  private static BridgeException notReady(String method) {
    return new BridgeException(BridgeProtocol.Errors.NOT_HANDSHAKEN,
        "桥接通道未就绪，无法调用 " + method);
  }

  private static <T> CompletableFuture<T> failedFuture(Throwable e) {
    CompletableFuture<T> f = new CompletableFuture<>();
    f.completeExceptionally(e);
    return f;
  }
}
