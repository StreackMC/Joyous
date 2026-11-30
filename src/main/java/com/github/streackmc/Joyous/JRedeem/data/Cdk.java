package com.github.streackmc.Joyous.JRedeem.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * 一条兑换码
 * <p>
 * 时间统一用 epoch 毫秒存（JSON 里就是普通数字，人也能看懂）。
 * {@code expires <= 0} 表示永不过期；{@code maxFulfill < 0} 表示不限总兑换次数；
 * {@code maxPerPlayer < 0} 表示不限每人兑换次数。
 * <p>
 * 两个可变的计数器：
 * <ul>
 *   <li>{@code hasFulfill} —— 全服累计兑换次数</li>
 *   <li>{@code records} —— 每个玩家各领了几次（见 {@link RedeemRecord}）</li>
 * </ul>
 * 兑换成功后两者<b>一起</b>加一再落库，落库失败必须一起回滚
 * （见 {@link com.github.streackmc.Joyous.JRedeem.RedeemService}），
 * 否则会出现「玩家没拿到东西但次数已经扣掉」或「记录没写进去所以能再领一次」。
 * <p>
 * 只有 {@code records} 才能回答「这个玩家领过没有」，{@code hasFulfill} 做不到——
 * 它只是一个总数，丢了玩家维度。<b>每人限次一律以 records 为判据。</b>
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class Cdk {

  /** 新建时默认每人只能领一次：兑换码的常态是「人手一个」 */
  public static final int DEFAULT_MAX_PER_PLAYER = 1;

  private final String code;
  private final long created;
  private final long expires;
  private final RedeemReward reward;
  private final int maxFulfill;
  private int hasFulfill;
  private int maxPerPlayer = DEFAULT_MAX_PER_PLAYER;
  /** UUID → 领取记录；一人一行，不是流水 */
  private final Map<UUID, RedeemRecord> records = new LinkedHashMap<>();

  public Cdk(String code, long created, long expires, RedeemReward reward,
      int maxFulfill, int hasFulfill) {
    this.code = code;
    this.created = created;
    this.expires = expires;
    this.reward = reward == null ? new RedeemReward() : reward;
    this.maxFulfill = maxFulfill;
    this.hasFulfill = Math.max(0, hasFulfill);
  }

  /** 新建一条：立即生效、永不过期、不限总次数、每人限 {@link #DEFAULT_MAX_PER_PLAYER} 次 */
  public static Cdk create(String code) {
    return create(code, DEFAULT_MAX_PER_PLAYER);
  }

  /** 新建一条并指定每人限次（{@code < 0} 不限） */
  public static Cdk create(String code, int maxPerPlayer) {
    Cdk cdk = new Cdk(code, System.currentTimeMillis(), 0L, new RedeemReward(), -1, 0);
    cdk.maxPerPlayer(maxPerPlayer);
    return cdk;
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
    Cdk cdk = new Cdk(code, created, expires, reward, maxFulfill, hasFulfill);
    // 老文件没有这个字段：默认就是「每人一次」，这正是本次要修正的行为
    cdk.maxPerPlayer((int) asLong(map.get("max_per_player"), DEFAULT_MAX_PER_PLAYER));
    cdk.readRecords(asMap(map.get("records")));
    return cdk;
  }

  public Map<String, Object> toMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("cdk", code);
    map.put("created", created);
    map.put("expires", expires);
    map.put("rewards", reward.toMap());
    map.put("max_fulfill", maxFulfill);
    map.put("has_fulfill", hasFulfill);
    map.put("max_per_player", maxPerPlayer);
    Map<String, Object> rows = new LinkedHashMap<>();
    for (RedeemRecord record : recordList()) {
      rows.put(record.player().toString(), record.toMap());
    }
    map.put("records", rows);
    return map;
  }

  private void readRecords(@Nullable Map<?, ?> raw) {
    if (raw == null) {
      return;
    }
    for (Map.Entry<?, ?> entry : raw.entrySet()) {
      RedeemRecord record = RedeemRecord.fromMap(entry.getKey(), asMap(entry.getValue()));
      if (record != null) {
        records.put(record.player(), record);
      }
    }
  }

  // ──────────────────────────────────────────────
  // 状态
  // ──────────────────────────────────────────────

  /** 已过期（{@code expires <= 0} 视为永久有效） */
  public boolean expired(long now) {
    return expires > 0 && now > expires;
  }

  /** 总次数已用尽（{@code maxFulfill < 0} 视为不限） */
  public boolean exhausted() {
    return maxFulfill >= 0 && hasFulfill >= maxFulfill;
  }

  /** 该玩家还能不能领（每人限次，{@code maxPerPlayer < 0} 视为不限） */
  public boolean playerLimitReached(UUID playerId) {
    return playerId != null && maxPerPlayer >= 0 && playerCount(playerId) >= maxPerPlayer;
  }

  /** 现在能不能兑（不含玩家维度；玩家维度用 {@link #playerLimitReached(UUID)}） */
  public boolean redeemable(long now) {
    return !expired(now) && !exhausted() && !reward.empty();
  }

  // ──────────────────────────────────────────────
  // 领取记录
  // ──────────────────────────────────────────────

  /** 这个玩家领过几次 */
  public int playerCount(UUID playerId) {
    if (playerId == null) {
      return 0;
    }
    RedeemRecord record = records.get(playerId);
    return record == null ? 0 : record.count();
  }

  /** 这个玩家的记录；没领过返回 null */
  @Nullable
  public RedeemRecord record(UUID playerId) {
    return playerId == null ? null : records.get(playerId);
  }

  /** 领过的玩家数 */
  public int uniquePlayers() {
    return records.size();
  }

  /** 全部记录，按首次领取时间升序（同时间按名字） */
  public List<RedeemRecord> recordList() {
    List<RedeemRecord> out = new ArrayList<>(records.values());
    out.sort(Comparator.comparingLong(RedeemRecord::first)
        .thenComparing(RedeemRecord::displayName, String.CASE_INSENSITIVE_ORDER));
    return out;
  }

  /**
   * 记一次领取：产生一条新记录实例并替换旧的
   * <p>
   * 会返回一份<b>旧状态的快照引用</b>（没有旧记录时返回 null），
   * 落库失败时直接把它交给 {@link #restoreRecord(UUID, RedeemRecord)} 即可回滚。
   *
   * @return 领取前的记录；首次领取返回 null
   */
  @Nullable
  public RedeemRecord addRedeem(UUID playerId, @Nullable String playerName, long at) {
    if (playerId == null) {
      return null;
    }
    RedeemRecord before = records.get(playerId);
    records.put(playerId, before == null
        ? new RedeemRecord(playerId, playerName, 1, at, at)
        : before.incremented(playerName, at));
    return before;
  }

  /** 回滚到 {@link #addRedeem} 返回的快照 */
  public void restoreRecord(UUID playerId, @Nullable RedeemRecord snapshot) {
    if (playerId == null) {
      return;
    }
    if (snapshot == null) {
      records.remove(playerId);
    } else {
      records.put(playerId, snapshot);
    }
  }

  /** 清掉某个玩家的记录（管理用：让 TA 可以重新兑换） */
  @Nullable
  public RedeemRecord removeRecord(UUID playerId) {
    return playerId == null ? null : records.remove(playerId);
  }

  /** 把一条记录放回去（清记录落库失败时回滚） */
  public void putRecord(RedeemRecord record) {
    if (record != null) {
      records.put(record.player(), record);
    }
  }

  /**
   * 按名字或 UUID 找记录（管理命令用）
   * <p>
   * 只查本地记录里的名字，<b>不</b>向 Mojang 反查 UUID——离线玩家也能查到，
   * 且不会因为改名 / 查不到而误判。
   */
  @Nullable
  public RedeemRecord findRecord(String nameOrId) {
    if (nameOrId == null || nameOrId.isBlank()) {
      return null;
    }
    String needle = nameOrId.trim();
    try {
      RedeemRecord byId = records.get(UUID.fromString(needle));
      if (byId != null) {
        return byId;
      }
    } catch (IllegalArgumentException ignored) {
      // 不是 UUID，按名字查
    }
    for (RedeemRecord record : records.values()) {
      if (record.name().equalsIgnoreCase(needle)) {
        return record;
      }
    }
    return null;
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

  public int maxPerPlayer() {
    return maxPerPlayer;
  }

  public void maxPerPlayer(int maxPerPlayer) {
    this.maxPerPlayer = maxPerPlayer;
  }

  /** 剩余可兑次数；不限次数返回 -1 */
  public int remaining() {
    return maxFulfill < 0 ? -1 : Math.max(0, maxFulfill - hasFulfill);
  }

  @Override
  public String toString() {
    return code + "(" + hasFulfill + "/" + (maxFulfill < 0 ? "∞" : String.valueOf(maxFulfill))
        + ",每" + (maxPerPlayer < 0 ? "∞" : String.valueOf(maxPerPlayer))
        + "," + records.size() + "人," + reward + ")";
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
