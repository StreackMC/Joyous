package com.github.streackmc.Joyous.JRedeem.data;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * 一条兑换码
 * <p>
 * 时间统一用 epoch 毫秒存（JSON 里就是普通数字，人也能看懂）。
 * {@code expires <= 0} 表示永不过期；{@code maxFulfill < 0} 表示不限兑换次数。
 * <p>
 * {@code hasFulfill} 是唯一可变的字段：兑换成功后先加一再落库，
 * 落库失败必须回滚（见 {@link com.github.streackmc.Joyous.JRedeem.RedeemService}），
 * 否则会出现「玩家没拿到东西但次数已经扣掉」。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class Cdk {

  private final String code;
  private final long created;
  private final long expires;
  private final RedeemReward reward;
  private final int maxFulfill;
  private int hasFulfill;

  public Cdk(String code, long created, long expires, RedeemReward reward,
      int maxFulfill, int hasFulfill) {
    this.code = code;
    this.created = created;
    this.expires = expires;
    this.reward = reward == null ? new RedeemReward() : reward;
    this.maxFulfill = maxFulfill;
    this.hasFulfill = Math.max(0, hasFulfill);
  }

  /** 新建一条：立即生效、永不过期、不限次数 */
  public static Cdk create(String code) {
    return new Cdk(code, System.currentTimeMillis(), 0L, new RedeemReward(), -1, 0);
  }

  // ──────────────────────────────────────────────
  // 读 / 写
  // ──────────────────────────────────────────────

  public static Cdk fromMap(Map<?, ?> map) {
    Object rawCode = map.get("cdk");
    if (rawCode == null) {
      // 早期草稿与手写文件里出现过 key / code 两种叫法
      rawCode = map.get("key");
    }
    if (rawCode == null) {
      rawCode = map.get("code");
    }
    String code = rawCode == null ? "" : rawCode.toString();
    long created = asLong(map.get("created"), 0L);
    long expires = asLong(map.get("expires"), 0L);
    int maxFulfill = (int) asLong(map.get("max_fulfill"), -1L);
    int hasFulfill = (int) asLong(map.get("has_fulfill"), 0L);
    RedeemReward reward = RedeemReward.fromMap(asMap(map.get("rewards")));
    return new Cdk(code, created, expires, reward, maxFulfill, hasFulfill);
  }

  public Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("cdk", code);
    map.put("created", created);
    map.put("expires", expires);
    map.put("rewards", reward.toMap());
    map.put("max_fulfill", maxFulfill);
    map.put("has_fulfill", hasFulfill);
    return map;
  }

  // ──────────────────────────────────────────────
  // 状态
  // ──────────────────────────────────────────────

  /** 已过期（{@code expires <= 0} 视为永久有效） */
  public boolean expired(long now) {
    return expires > 0 && now > expires;
  }

  /** 次数已用尽（{@code maxFulfill < 0} 视为不限） */
  public boolean exhausted() {
    return maxFulfill >= 0 && hasFulfill >= maxFulfill;
  }

  /** 现在能不能兑 */
  public boolean redeemable(long now) {
    return !expired(now) && !exhausted() && !reward.empty();
  }

  // ──────────────────────────────────────────────
  // 字段
  // ──────────────────────────────────────────────

  public String code() {
    return code;
  }

  public long created() {
    return created;
  }

  public long expires() {
    return expires;
  }

  public RedeemReward reward() {
    return reward;
  }

  public int maxFulfill() {
    return maxFulfill;
  }

  public int hasFulfill() {
    return hasFulfill;
  }

  public void hasFulfill(int hasFulfill) {
    this.hasFulfill = Math.max(0, hasFulfill);
  }

  /** 剩余可兑次数；不限次数返回 -1 */
  public int remaining() {
    return maxFulfill < 0 ? -1 : Math.max(0, maxFulfill - hasFulfill);
  }

  @Override
  public String toString() {
    return code + "(" + hasFulfill + "/" + (maxFulfill < 0 ? "∞" : String.valueOf(maxFulfill))
        + "," + reward + ")";
  }

  // ──────────────────────────────────────────────
  // 工具
  // ──────────────────────────────────────────────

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

  @Nullable
  private static Map<?, ?> asMap(@Nullable Object raw) {
    return raw instanceof Map<?, ?> map ? map : null;
  }
}
