package com.github.streackmc.Joyous.Entroprix;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.IPageContext;
import com.github.streackmc.Joyous.utils.interact.PageArbiter;
import com.github.streackmc.Joyous.utils.interact.PagePriorityEnum;
import com.github.streackmc.Joyous.utils.interact.chestui.AbstractGuiPage;
import com.github.streackmc.Joyous.utils.interact.chestui.Canvas;
import com.github.streackmc.Joyous.utils.interact.chestui.Click;
import com.github.streackmc.Joyous.utils.interact.chestui.ClickPolicy;
import com.github.streackmc.Joyous.utils.interact.chestui.InteractContainerEnum;
import com.github.streackmc.Joyous.utils.interact.input.ChatPrompt;
import com.github.streackmc.Joyous.utils.interact.Text;

import net.kyori.adventure.text.Component;

/**
 * 奖励物品列表的编辑
 * <p>
 * 物品是「登记」进来的，不是搬进来的：Shift+左键点背包里的东西，这里就多一条同样的记录，
 * 原物品<b>不会</b>被拿走。这样既不用放开上半区的搬运权限，也不会出现「编辑到一半物品被吞」。
 * <p>
 * 工作副本在构造时快照一份，按「取消」就原样恢复——所以退出这个页面必须显式二选一。
 *
 * @author Neonai
 * @since 0.4.1
 */
final class EntroprixItemEditPage extends AbstractGuiPage {

  static final String KEY = "entroprix.editor.items";

  /** 内容区 0~44（5 行），底行留给按钮 */
  private static final int PER_PAGE = 45;

  private static final int SLOT_PREV = 45;
  private static final int SLOT_SAVE = 47;
  private static final int SLOT_CANCEL = 51;
  private static final int SLOT_NEXT = 53;

  private final Reward reward;
  private final List<RewardItem> snapshot;
  private int page;

  EntroprixItemEditPage(Reward reward) {
    this.reward = reward;
    this.snapshot = new ArrayList<>(reward.items());
  }

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String purpose() {
    return Integer.toHexString(System.identityHashCode(reward));
  }

  @Override
  public boolean keepable() {
    return true;
  }

  @Override
  public InteractContainerEnum container() {
    return InteractContainerEnum.CHEST;
  }

  @Override
  public int rows() {
    return 6;
  }

  @Override
  public Component title(Player viewer) {
    return Canvas.title(viewer, i18n.tr("entroprix.editor.items_title"));
  }

  /** 上半区独占；背包侧放行整理，Shift+左键仍会转发进来做登记 */
  @Override
  public ClickPolicy policy() {
    return ClickPolicy.TRANSFER_ONLY;
  }

  // ──────────────────────────────────────────────
  // 渲染
  // ──────────────────────────────────────────────

  @Override
  public void render(IPageContext ctx, Canvas canvas) {
    canvas.clear();
    List<RewardItem> items = reward.items();
    int start = page * PER_PAGE;
    for (int i = 0; i < PER_PAGE; i++) {
      int index = start + i;
      if (index >= items.size()) {
        break;
      }
      canvas.set(i, card(items.get(index), index, ctx.player()));
    }
    for (int i = 45; i < 54; i++) {
      canvas.set(i, separator(ctx.player()));
    }
    if (page > 0) {
      canvas.set(SLOT_PREV, Canvas.button(Material.ARROW, i18n.tr("entroprix.editor.prev"),
          List.of(i18n.tr("entroprix.editor.page", page + 1, pageCount()))));
    }
    canvas.set(SLOT_SAVE, Canvas.button(Material.EMERALD, i18n.tr("entroprix.editor.save"),
        List.of(i18n.tr("entroprix.editor.save_hint"))));
    canvas.set(SLOT_CANCEL, Canvas.button(Material.BARRIER, i18n.tr("entroprix.editor.cancel"),
        List.of(i18n.tr("entroprix.editor.cancel_hint"))));
    if ((page + 1) * PER_PAGE < items.size()) {
      canvas.set(SLOT_NEXT, Canvas.button(Material.ARROW, i18n.tr("entroprix.editor.next"),
          List.of(i18n.tr("entroprix.editor.page", page + 1, pageCount()))));
    }
  }

  private int pageCount() {
    return Math.max(1, (reward.items().size() + PER_PAGE - 1) / PER_PAGE);
  }

  private static ItemStack separator(Player viewer) {
    return EntroprixPane.separator(viewer);
  }

  private static ItemStack card(RewardItem entry, int index, Player viewer) {
    ItemStack item = entry.create(viewer);
    ItemMeta meta = item.getItemMeta();
    if (meta == null) {
      return item;
    }
    List<Component> lore = new ArrayList<>();
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.items.index", index + 1)));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.items.id", entry.id())));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.items.amount", entry.amount())));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.items.name",
        entry.name() == null ? "-" : Text.resolve(viewer, entry.name()))));
    if (entry.stack() != null) {
      lore.add(Canvas.legacy(i18n.tr(entry.snapshotBroken()
          ? "entroprix.editor.items.stack_broken"
          : "entroprix.editor.items.stack")));
    }
    lore.add(Canvas.legacy(""));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.items.hint")));
    meta.lore(lore);
    item.setItemMeta(meta);
    return item;
  }

  // ──────────────────────────────────────────────
  // 点击
  // ──────────────────────────────────────────────

  @Override
  public Verdict onClick(IPageContext ctx, Click click) {
    Player player = click.player();

    if (!click.top()) {
      if (click.click() == org.bukkit.event.inventory.ClickType.SHIFT_LEFT) {
        append(ctx, click.event().getCurrentItem());
      }
      return Verdict.HANDLED;
    }

    int slot = click.slot();
    if (slot >= 45) {
      switch (slot) {
        case SLOT_PREV -> {
          if (page > 0) {
            page--;
            repaint(ctx);
          }
        }
        case SLOT_NEXT -> {
          if ((page + 1) * PER_PAGE < reward.items().size()) {
            page++;
            repaint(ctx);
          }
        }
        case SLOT_SAVE -> ctx.close();
        case SLOT_CANCEL -> {
          reward.items().clear();
          reward.items().addAll(snapshot);
          ctx.close();
        }
        default -> {
        }
      }
      return Verdict.HANDLED;
    }

    int index = page * PER_PAGE + slot;
    List<RewardItem> items = reward.items();
    if (index >= items.size()) {
      return Verdict.HANDLED;
    }

    if (click.click() == org.bukkit.event.inventory.ClickType.DROP
        || click.click() == org.bukkit.event.inventory.ClickType.CONTROL_DROP) {
      items.remove(index);
      repaint(ctx);
      return Verdict.HANDLED;
    }

    if (click.shift() && click.right()) {
      chat(ctx, i18n.tr("entroprix.editor.items.name_field"),
          items.get(index).name() == null ? "" : items.get(index).name(), value -> {
            int at = index;
            if (at >= reward.items().size()) {
              return;
            }
            // withName / withAmount 而不是 new RewardItem(...)：后者很容易漏掉 stack 字段，
            // 一改名字就把附魔和 lore 洗掉
            RewardItem old = reward.items().get(at);
            reward.items().set(at, old.withName("unset".equalsIgnoreCase(value) ? null : value));
            repaintVisible(player);
          });
      return Verdict.HANDLED;
    }

    if (click.right()) {
      chat(ctx, i18n.tr("entroprix.editor.items.amount_field"),
          String.valueOf(items.get(index).amount()), value -> {
            int at = index;
            if (at >= reward.items().size()) {
              return;
            }
            try {
              int amount = Integer.parseInt(value.trim());
              reward.items().set(at, reward.items().get(at).withAmount(amount));
            } catch (NumberFormatException ignored) {
              // 非法数字保持原值
            }
            repaintVisible(player);
          });
      return Verdict.HANDLED;
    }

    if (click.holding()) {
      // 用光标上的物品覆盖这一条（同样不消耗光标）
      items.set(index, RewardItem.of(click.cursor()));
      repaint(ctx);
    }
    return Verdict.HANDLED;
  }

  /** 背包侧 Shift+左键：登记一条 */
  private void append(IPageContext ctx, @Nullable ItemStack fromInventory) {
    if (fromInventory == null || fromInventory.getType().isAir()) {
      return;
    }
    reward.items().add(RewardItem.of(fromInventory));
    page = (reward.items().size() - 1) / PER_PAGE;
    repaint(ctx);
  }

  private void chat(IPageContext ctx, String label, String oldValue,
      java.util.function.Consumer<String> consumer) {
    Player player = ctx.player();
    if (player == null) {
      return;
    }
    PageArbiter.get().open(player,
        new EntroprixFieldChatPage(ChatPrompt.of(label, oldValue == null ? "" : oldValue), consumer),
        PagePriorityEnum.INSTANT);
  }

  private void repaintVisible(Player player) {
    if (player == null) {
      return;
    }
    IPageContext ctx = PageArbiter.get().visible(player);
    if (ctx != null && ctx.page() == this) {
      repaint(ctx);
    }
  }
}
