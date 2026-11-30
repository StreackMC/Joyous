package com.github.streackmc.Joyous.JRedeem;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.JRedeem.data.Cdk;
import com.github.streackmc.Joyous.JRedeem.data.CdkStore;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.jlogger;

/**
 * 兑换码业务逻辑
 * <p>
 * 兑换的顺序是刻意的：<b>先扣次数并落库，成功之后才发放</b>。反过来（先发再记）一旦落库失败，
 * 同一条码可以被无限次兑换；而现在最坏情况是「次数扣了、东西没发到」，属于可人工补的偏差。
 * 落库失败会立刻把内存里的计数回滚，保证内存与磁盘一致。
 * <p>
 * 奖励发放不经过任何界面：指令直接以控制台身份执行，物品直接进背包（塞不下就掉在脚下）。
 * 这也是与 Entroprix 的唯一行为差异——兑换码不需要「揭晓」这个过程。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RedeemService {

  /** 口令长度上限（UUID 带连字符是 36，留足余量给自定义口令） */
  private static final int MAX_CODE_LENGTH = 64;

  private RedeemService() {
  }

  /** 兑换结果 */
  public enum Status {
    OK,
    NOT_FOUND,
    EXPIRED,
    EXHAUSTED,
    EMPTY,
    STORAGE_FAILED
  }

  /** 创建结果（{@code errorKey} 为 null 表示成功） */
  public record CreateResult(@Nullable Cdk cdk, @Nullable String errorKey) {
    public boolean ok() {
      return cdk != null;
    }
  }

  // ──────────────────────────────────────────────
  // 兑换
  // ──────────────────────────────────────────────

  public static Status redeem(Player player, String rawCode) {
    if (player == null) {
      return Status.NOT_FOUND;
    }
    Cdk cdk = CdkStore.find(rawCode);
    if (cdk == null) {
      return Status.NOT_FOUND;
    }
    long now = System.currentTimeMillis();
    if (cdk.expired(now)) {
      return Status.EXPIRED;
    }
    if (cdk.exhausted()) {
      return Status.EXHAUSTED;
    }
    if (cdk.reward().empty()) {
      return Status.EMPTY;
    }

    int before = cdk.hasFulfill();
    cdk.hasFulfill(before + 1);
    if (!CdkStore.save()) {
      cdk.hasFulfill(before);
      return Status.STORAGE_FAILED;
    }

    executeCommands(player, cdk.reward().cmd());
    giveItems(player, cdk.reward().createItems());
    jlogger.debug("JRedeem %s 使用了兑换码 %s（累计 %s 次）",
        player.getName(), cdk.code(), cdk.hasFulfill());
    return Status.OK;
  }

  private static void executeCommands(Player player, List<String> commands) {
    boolean hasPapi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
    for (String raw : commands) {
      if (raw == null || raw.isBlank()) {
        continue;
      }
      // dispatchCommand 不接受前导斜杠，配置里写成 "/say hi" 是常见手误
      String cmd = raw.trim();
      while (cmd.startsWith("/")) {
        cmd = cmd.substring(1).trim();
      }
      if (cmd.isEmpty()) {
        continue;
      }
      cmd = cmd.replace("[player]", player.getName());
      if (hasPapi) {
        cmd = i18n.getPHparsed(player, cmd);
      }
      try {
        if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd)) {
          jlogger.warn("JRedeem 兑换码指令执行失败：%s", cmd);
        }
      } catch (Exception e) {
        jlogger.err("JRedeem 兑换码指令异常：%s", cmd, e.getLocalizedMessage(), e);
      }
    }
  }

  private static void giveItems(Player player, List<ItemStack> items) {
    for (ItemStack item : items) {
      if (item == null || item.getType().isAir()) {
        continue;
      }
      for (ItemStack rest : player.getInventory().addItem(item).values()) {
        player.getWorld().dropItemNaturally(player.getLocation(), rest);
      }
    }
  }

  // ──────────────────────────────────────────────
  // 创建
  // ──────────────────────────────────────────────

  /**
   * 新建一条兑换码
   *
   * @param requested 指定口令；{@code null} / 空白则生成全大写 UUID v4
   */
  public static CreateResult create(@Nullable String requested) {
    String code = (requested == null || requested.isBlank())
        ? generateCode()
        : requested.trim();

    String error = codeError(code);
    if (error != null) {
      return new CreateResult(null, error);
    }
    if (CdkStore.exists(code)) {
      return new CreateResult(null, "exists");
    }

    Cdk cdk = Cdk.create(code);
    CdkStore.put(cdk);
    if (!CdkStore.save()) {
      CdkStore.discard(code);
      return new CreateResult(null, "storage_failed");
    }
    return new CreateResult(cdk, null);
  }

  /** 全大写 UUID v4 */
  public static String generateCode() {
    return UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
  }

  /**
   * 校验口令
   *
   * @return 合法返回 null，否则返回错误原因（{@code empty} / {@code too_long} / {@code invalid}）
   */
  @Nullable
  public static String codeError(String code) {
    if (code == null || code.isBlank()) {
      return "empty";
    }
    if (code.length() > MAX_CODE_LENGTH) {
      return "too_long";
    }
    for (int i = 0; i < code.length(); i++) {
      char c = code.charAt(i);
      // 口令要在聊天栏里手打，空白与控制字符只会制造麻烦
      if (Character.isWhitespace(c) || Character.isISOControl(c)) {
        return "invalid";
      }
    }
    return null;
  }
}
