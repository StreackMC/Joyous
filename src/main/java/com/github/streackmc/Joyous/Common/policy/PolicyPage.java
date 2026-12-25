package com.github.streackmc.Joyous.Common.policy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.DetachReasonEnum;
import com.github.streackmc.Joyous.utils.interact.IPageContext;
import com.github.streackmc.Joyous.utils.interact.Text;
import com.github.streackmc.Joyous.utils.interact.chestui.AbstractGuiPage;
import com.github.streackmc.Joyous.utils.interact.chestui.Canvas;
import com.github.streackmc.Joyous.utils.interact.chestui.Click;
import com.github.streackmc.Joyous.utils.interact.chestui.ClickPolicy;
import com.github.streackmc.Joyous.utils.interact.chestui.InteractContainerEnum;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * 用户协议弹窗
 * <p>
 * 布局（行数随协议条数伸缩，最少 3 行、最多 6 行）：
 * <pre>
 *   第 1 行          居中一个标题按钮（点击无反应）
 *   中间若干行        协议条目，按 9 列一行居中摆放
 *   最后一行          同意 / 不同意
 * </pre>
 * 点协议条目会先关闭界面，再在聊天栏发一条可点击的链接（浏览器打开），
 * 并在稍后自动重新弹出协议界面——聊天栏在箱子界面打开时会被挡住，所以必须先让界面退场；
 * 点「同意」记录阅读状态并继续游戏；点「不同意」踢出服务器；直接关闭界面（ESC）视作尚未确认，
 * 下一 tick 重新弹窗（「需要同意才能继续」，不能靠 ESC 绕过）。
 * 进服瞬间界面若被登录插件拦截（如 AuthMe 对未登录玩家取消 {@code InventoryOpenEvent}），
 * 收起本次弹窗并在玩家登录后第一次移动时补弹。
 *
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
public final class PolicyPage extends AbstractGuiPage {

  static final String KEY = "common.policyhelper";

  /** 第一行居中的标题按钮槽位 */
  private static final int TITLE_SLOT = 4;

  private final PolicyUi ui;
  private final List<PolicyEntry> entries;
  private final int rows;
  private final Map<Integer, PolicyEntry> linkSlots = new LinkedHashMap<>();
  private final int confirmSlot;
  private final int cancelSlot;

  /** 是否已作出选择（同意或拒绝）；作出后关闭流程不再重复处理 */
  private boolean resolved;
  /** 是否为了给聊天栏让位而主动关闭（此时关闭不算「拒绝」，稍后会重新弹窗） */
  private boolean viewingLink;
  /** 界面是否被外部取消而根本没打开（如登录插件拦截未登录玩家）：待玩家移动后补弹，不计为拒绝 */
  private boolean openCancelled;

  PolicyPage(List<PolicyEntry> entries, PolicyUi ui) {
    this.entries = List.copyOf(entries);
    this.ui = ui;
    int itemRows = Math.max(1, (this.entries.size() + 8) / 9);
    if (itemRows > 4) {
      // 箱子界面最多 6 行，除去标题行与按钮行只剩 4 行可用
      itemRows = 4;
    }
    this.rows = itemRows + 2;
    this.confirmSlot = (rows - 1) * 9 + 2;
    this.cancelSlot = (rows - 1) * 9 + 6;

    int shown = Math.min(this.entries.size(), itemRows * 9);
    int index = 0;
    for (int row = 0; row < itemRows && index < shown; row++) {
      int count = Math.min(9, shown - index);
      int start = (row + 1) * 9 + (9 - count) / 2;
      for (int i = 0; i < count; i++) {
        linkSlots.put(start + i, this.entries.get(index++));
      }
    }
  }

  @Override
  public String key() {
    return KEY;
  }

  /** 可保留：被其他页面临时顶下去后回来仍是同一个确认框 */
  @Override
  public boolean keepable() {
    return true;
  }

  @Override
  public boolean stillValid() {
    return PolicyHelper.available();
  }

  @Override
  public InteractContainerEnum container() {
    return InteractContainerEnum.CHEST;
  }

  @Override
  public int rows() {
    return rows;
  }

  @Override
  public Component title(Player viewer) {
    return Canvas.title(viewer, ui.title());
  }

  @Override
  public ClickPolicy policy() {
    return ClickPolicy.STRICT;
  }

  // ──────────────────────────────────────────────
  // 渲染
  // ──────────────────────────────────────────────

  @Override
  public void render(IPageContext ctx, Canvas canvas) {
    canvas.clear();
    Player viewer = ctx.player();
    PolicyUi.Button titleBtn = ui.titleButton();
    canvas.set(TITLE_SLOT,
        icon(viewer, titleBtn.icon(), titleBtn.name(), titleBtn.lines(), titleBtn.glint()));
    for (Map.Entry<Integer, PolicyEntry> slot : linkSlots.entrySet()) {
      PolicyEntry entry = slot.getValue();
      canvas.set(slot.getKey(),
          icon(viewer, entry.icon(), entry.title(), entry.extraLore(), entry.glint()));
    }
    PolicyUi.Button confirm = ui.confirm();
    canvas.set(confirmSlot,
        icon(viewer, confirm.icon(), confirm.name(), confirm.lines(), confirm.glint()));
    PolicyUi.Button cancel = ui.cancel();
    canvas.set(cancelSlot,
        icon(viewer, cancel.icon(), cancel.name(), cancel.lines(), cancel.glint()));
  }

  private static ItemStack icon(@Nullable Player viewer, Material material, String name,
      List<String> lore, boolean glint) {
    Material iconMaterial = material == null || material.isAir() ? Material.PAPER : material;
    ItemStack stack = new ItemStack(iconMaterial);
    ItemMeta meta = stack.getItemMeta();
    if (meta == null) {
      return stack;
    }
    meta.displayName(Text.component(viewer, name));
    List<Component> lines = Text.components(viewer, lore);
    if (!lines.isEmpty()) {
      meta.lore(lines);
    }
    if (glint) {
      meta.setEnchantmentGlintOverride(true);
    }
    stack.setItemMeta(meta);
    return stack;
  }

  // ──────────────────────────────────────────────
  // 点击
  // ──────────────────────────────────────────────

  @Override
  public Verdict onClick(IPageContext ctx, Click click) {
    if (!click.top()) {
      return Verdict.HANDLED;
    }
    Player player = ctx.player();
    if (click.slot() == confirmSlot) {
      accept(ctx, player);
      return Verdict.HANDLED;
    }
    if (click.slot() == cancelSlot) {
      refuse(ctx, player);
      return Verdict.HANDLED;
    }
    PolicyEntry entry = linkSlots.get(click.slot());
    if (entry != null && player != null) {
      // 箱子界面会挡住聊天栏：先关界面让聊天可见，再发链接，稍后自动重弹
      viewingLink = true;
      sendLink(player, entry);
      ctx.close();
    }
    return Verdict.HANDLED;
  }

  private void accept(IPageContext ctx, @Nullable Player player) {
    if (resolved) {
      return;
    }
    resolved = true;
    if (player != null) {
      PolicyHelper.markAccepted(player.getUniqueId());
      player.sendMessage(Text.legacy(i18n.tr("common.policyhelper.accepted")));
    }
    ctx.close();
  }

  private void refuse(IPageContext ctx, @Nullable Player player) {
    if (resolved) {
      return;
    }
    resolved = true;
    ctx.close();
    if (player != null && player.isOnline()) {
      player.kick(Text.legacy(i18n.tr("common.policyhelper.refused")));
    }
  }

  /**
   * 在聊天栏发一条可点击的链接
   * <p>
   * 调用前界面已经关闭或即将关闭——箱子界面打开时聊天栏会被挡住，
   * 若界面不动，玩家根本看不到这条链接。
   */
  private static void sendLink(Player player, PolicyEntry entry) {
    Component label = Text.component(player, entry.title())
        .decorate(TextDecoration.UNDERLINED)
        .clickEvent(ClickEvent.openUrl(entry.url()))
        .hoverEvent(HoverEvent.showText(
            Text.legacy(i18n.tr("common.policyhelper.link_hover", entry.url()))));
    player.sendMessage(Text.legacy(i18n.tr("common.policyhelper.link_prefix")).append(label));
    double seconds = PolicyHelper.linkReopenTicks() / 20.0;
    player.sendMessage(Text.legacy(i18n.tr("common.policyhelper.link_return",
        String.format(java.util.Locale.ROOT, seconds == Math.rint(seconds) ? "%.0f" : "%.1f", seconds))));
  }

  // ──────────────────────────────────────────────
  // 生命周期
  // ──────────────────────────────────────────────

  @Override
  public void onOpenCancelled(IPageContext ctx) {
    // 界面被登录插件拦下（玩家还没登录）：屏幕上什么都没出现，不算拒绝，也不立刻重试挡聊天栏；
    // 收起本页，等玩家完成登录并第一次移动后由 PolicyListener 补弹
    openCancelled = true;
    ctx.close();
  }

  @Override
  public void onDetach(IPageContext ctx, DetachReasonEnum why) {
    super.onDetach(ctx, why);
    if (resolved) {
      return;
    }
    Player player = ctx.player();
    if (player == null || !player.isOnline()) {
      return;
    }
    if (openCancelled) {
      PolicyHelper.awaitMove(player);
      return;
    }
    switch (why) {
      case CLOSED -> {
        if (viewingLink) {
          // 为了看聊天栏里的链接而主动关掉界面：不是拒绝，稍后把协议界面弹回来
          Bukkit.getScheduler().runTaskLater(Joyous.plugin,
              () -> PolicyHelper.prompt(player), PolicyHelper.linkReopenTicks());
          return;
        }
        // 直接按 ESC 关掉界面则重新弹窗
        Bukkit.getScheduler().runTask(Joyous.plugin, () -> PolicyHelper.prompt(player));
      }
      case REPLACED -> {
        // 被别的页面用一个更强制的优先度顶掉：下一 tick 再排一次，直到玩家作出选择
        Bukkit.getScheduler().runTask(Joyous.plugin, () -> PolicyHelper.prompt(player));
      }
      default -> {
        // QUIT / SHUTDOWN / INVALID / DISCARDED / TIMEOUT：不追着弹
      }
    }
  }
}
