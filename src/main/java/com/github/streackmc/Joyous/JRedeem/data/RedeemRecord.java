package com.github.streackmc.Joyous.JRedeem.data;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * 一个玩家对一条兑换码的领取记录
 * <p>
 * 以 UUID 为身份（玩家改名不影响判定），同时冗余一份当时的玩家名——名字只是给人看的，
 * 查询与去重一律以 UUID 为准。因此这类记录在 JSON 里是<b>一人一行</b>的聚合，
 * 而不是每兑换一次追加一条流水：领了 3 次就是 {@code count: 3}，
 * 文件体积与「有多少人领过」成正比，而不是与「总共被领了多少次」成正比。
 * <p>
 * {@code first} / {@code last} 都是 epoch 毫秒。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RedeemRecord {

  private final UUID player;
  private String name;
  private int count;
  private final long first;
  private long last;

  public RedeemRecord(UUID player, @Nullable String name, int count, long first, long last) {
    this.player = player;
    this.name = name == null ? "" : name;
    this.count = Math.max(0, count);
    this.first = first <= 0 ? last : first;
    this.last = last;
  }

  /**
   * 从 JSON 的一行解析
   *
   * @param rawKey 记录在 {@code records} 里的键（UUID 字符串）
   * @param map    {@code {"name": "...", "count": 1, "first": t, "last": t}}
   * @return 解析结果；键不是合法 UUID 或内容为空时返回 null
   */
  @Nullable
  public static RedeemRecord fromMap(@Nullable Object rawKey, @Nullable Map<?, ?> map) {
    if (rawKey == null || map == null) {
      return null;
    }
    UUID id;
    try {
      id = UUID.fromString(rawKey.toString().trim());
    } catch (IllegalArgumentException ignored) {
      // 早期草稿可能用玩家名当键——没有 UUID 就无法可靠去重，只能丢弃
      return null;
    }
    Object rawName = map.get("name");
    int count = (int) asLong(map.get("count"), 1L);
    long last = asLong(map.get("last"), 0L);
    long first = asLong(map.get("first"), last);
    return new RedeemRecord(id, rawName == null ? "" : rawName.toString(), count, first, last);
  }

  public Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("name", name);
    map.put("count", count);
    map.put("first", first);
    map.put("last", last);
    return map;
  }

  /** 深拷贝（落库失败时要拿它把内存改回去） */
  public RedeemRecord copy() {
    return new RedeemRecord(player, name, count, first, last);
  }

  /** 再领一次：产生一条新实例，旧实例保持不变，可直接当作回滚快照 */
  public RedeemRecord incremented(String playerName, long at) {
    String latest = playerName == null || playerName.isBlank() ? name : playerName;
    return new RedeemRecord(player, latest, count + 1, first, at);
  }

  // ──────────────────────────────────────────────
  // 字段
  // ──────────────────────────────────────────────

  public UUID player() {
    return player;
  }

  /** 最近一次兑换时记录的玩家名 */
  public String name() {
    return name;
  }

  public int count() {
    return count;
  }

  public long first() {
    return first;
  }

  public long last() {
    return last;
  }

  /** 展示用名字：没有记录到名字时退回 UUID 前 8 位 */
  public String displayName() {
    return name.isBlank() ? player.toString().substring(0, 8) : name;
  }

  @Override
  public String toString() {
    return displayName() + " x" + count;
  }

  private static long asLong(@Nullable Object raw, long fallback) {
    if (raw instanceof Number number) {
      return number.longValue();
    }
    if (raw != null) {
      try {
        return Long.parseLong(raw.toString().trim());
      } catch (NumberFormatException ignored) {
        return fallback;
      }
    }
    return fallback;
  }
}
