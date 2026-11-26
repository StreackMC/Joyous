package com.github.streackmc.Joyous.Neonaic.bridge;

/**
 * Joyous ↔ Neonaic 桥接协议常量（V3）。
 * <p>
 * V3 把 Minecraft 聊天当成一个普通聊天平台：本端只负责
 * 「把玩家聊天交上去（{@code chat.publish}）」与「把内核消息显示出来（{@code chat.toMc}）」，
 * 命令解析、AI 判定与身份绑定全部收归 Neonaic 内核。
 * <p>
 * 本类是 Java 侧的**唯一事实来源**，与 Neonaic 侧
 * {@code extensions/joyous3/PROTOCOL-V3.md} 及 {@code src/protocol/constants.js} 一一对应。
 *
 * @since 0.3.0
 */
public final class BridgeProtocol {

  /** 协议名称（握手时交换，用于拒绝「连错套接字 / 连错对端」） */
  public static final String PROTOCOL_NAME = "neonai-joyous-bridge";

  /** 协议主版本：V3 只保留聊天收发；V3 起接受对端 {@code v >= 3} */
  public static final int PROTOCOL_VERSION = 3;

  /** 可接受的最低对端主版本 */
  public static final int PROTOCOL_MIN_VERSION = 3;

  /** 帧分隔符：一帧 = 一行 JSON + 一个 LF */
  public static final String FRAME_DELIMITER = "\n";

  /** 单帧字节上限（1 MiB） */
  public static final int MAX_FRAME_BYTES = 1 << 20;

  /** 单条聊天文本上限（与 Neonaic 侧保持一致） */
  public static final int MAX_CHAT_LENGTH = 8192;

  /** 角色标识 */
  public static final class Roles {
    public static final String NEONAI = "neonai";
    public static final String JOYOUS = "joyous";

    private Roles() {
    }
  }

  /** 帧类型 */
  public static final class Frames {
    public static final String HELLO = "hello";
    public static final String WELCOME = "welcome";
    public static final String REQUEST = "request";
    public static final String RESPONSE = "response";
    public static final String EVENT = "event";
    public static final String PING = "ping";
    public static final String PONG = "pong";

    private Frames() {
    }
  }

  /** 方法名（V3 只有三个） */
  public static final class Methods {
    /** Joyous → Neonaic：把一条 MC 聊天交给内核 */
    public static final String CHAT_PUBLISH = "chat.publish";
    /** Neonaic → Joyous：把一条统一消息渲染进 MC */
    public static final String CHAT_TO_MC = "chat.toMc";
    /** Neonaic → Joyous：可选的服务器状态查询 */
    public static final String STATUS_QUERY = "status.query";

    private Methods() {
    }
  }

  /** 能力常量（握手帧 capabilities） */
  public static final class Capabilities {
    public static final String CHAT_PUBLISH = "chat.publish";
    public static final String CHAT_TO_MC = "chat.toMc";
    public static final String STATUS_QUERY = "status.query";

    private Capabilities() {
    }
  }

  /** 协议错误码（V3 §10） */
  public static final class Errors {
    public static final String BAD_FRAME = "bad_frame";
    public static final String FRAME_TOO_LARGE = "frame_too_large";
    public static final String UNSUPPORTED_VERSION = "unsupported_version";
    public static final String HANDSHAKE_TIMEOUT = "handshake_timeout";
    public static final String NOT_HANDSHAKEN = "not_handshaken";
    public static final String UNKNOWN_METHOD = "unknown_method";
    public static final String INVALID_ARGUMENT = "invalid_argument";
    public static final String TIMEOUT = "timeout";
    public static final String INTERNAL_ERROR = "internal_error";

    private Errors() {
    }
  }

  /** 默认超时（毫秒） */
  public static final class Timeouts {
    public static final long HANDSHAKE = 5000L;
    /** AI 生成可能很慢，V3 §5.3 建议请求超时 ≥ 60s */
    public static final long REQUEST = 60000L;
    public static final long HEARTBEAT = 30000L;

    private Timeouts() {
    }
  }

  private BridgeProtocol() {
  }
}
