package com.github.streackmc.Joyous.Entroprix;

import java.util.ArrayList;
import java.util.List;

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

import net.kyori.adventure.text.Component;

/**
 * 卡池奖励列表
 * <p>
 * 每格一条奖励，图标就是它在弹窗里显示的样子，Lore 里补上编辑需要的信息。
 * 左键进详情、Shift+右键删除、底行新增与翻页。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class EntroprixEditorPage extends AbstractGuiPage {

  static final String KEY = "entroprix.editor.list";

  private static final int CONTENT_FROM = 9;
  private static final int CONTENT_TO = 44;
  private static final int PER_PAGE = CONTENT_TO - CONTENT_FROM + 1;

  private static final int SLOT_PREV = 45;
  private static final int SLOT_ADD = 49;
  private static final int SLOT_NEXT = 53;

  private final String pool;
  private int page;

  EntroprixEditorPage(String pool) {
    this.pool = pool;
  }

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String purpose() {
    return pool;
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
    return Canvas.title(viewer, i18n.tr("entroprix.editor.title", pool));
  }

  @Override
  public ClickPolicy policy() {
    return ClickPolicy.STRICT;
  }

  @Override
  public void render(IPageContext ctx, Canvas canvas) {
    canvas.clear();
    for (int i = 0; i < 9; i++) {
      canvas.set(i, separator(ctx.player()));
    }
    for (int i = 45; i < 54; i++) {
      canvas.set(i, separator(ctx.player()));
    }

    List<Reward> rewards = RewardPools.rewards(pool);
    int start = page * PER_PAGE;
    for (int i = 0; i < PER_PAGE; i++) {
      int index = start + i;
      if (index >= rewards.size()) {
        break;
      }
      canvas.set(CONTENT_FROM + i, card(rewards.get(index), ctx.player()));
    }

    if (page > 0) {
      canvas.set(SLOT_PREV, Canvas.button(Material.ARROW, i18n.tr("entroprix.editor.prev"),
          List.of(i18n.tr("entroprix.editor.page", page + 1, pageCount(rewards.size())))));
    }
    canvas.set(SLOT_ADD, Canvas.button(Material.LIME_DYE, i18n.tr("entroprix.editor.add"),
        List.of(i18n.tr("entroprix.editor.add_hint"))));
    if ((page + 1) * PER_PAGE < rewards.size()) {
      canvas.set(SLOT_NEXT, Canvas.button(Material.ARROW, i18n.tr("entroprix.editor.next"),
          List.of(i18n.tr("entroprix.editor.page", page + 1, pageCount(rewards.size())))));
    }
  }

  private static int pageCount(int total) {
    return Math.max(1, (total + PER_PAGE - 1) / PER_PAGE);
  }

  private static ItemStack separator(Player viewer) {
    return EntroprixPane.separator(viewer);
  }

  /** 一条奖励的卡片：图标 + 编辑信息 */
  private static ItemStack card(Reward reward, Player viewer) {
    ItemStack item = reward.displayItem(viewer);
    ItemMeta meta = item.getItemMeta();
    if (meta == null) {
      return item;
    }
    List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
    lore.add(Canvas.legacy(""));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.card.rate", reward.rate())));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.card.kind",
        EntroprixConf.kindLabel(reward.kind()))));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.card.cmd", reward.cmd().size())));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.card.item", reward.items().size())));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.card.advancement",
        reward.advancement() == null ? i18n.tr("entroprix.editor.inherit")
            : (reward.advancement() ? i18n.tr("entroprix.editor.on") : i18n.tr("entroprix.editor.off")))));
    lore.add(Canvas.legacy(i18n.tr("entroprix.editor.card.hint")));
    meta.lore(lore);
    item.setItemMeta(meta);
    return item;
  }

  @Override
  public Verdict onClick(IPageContext ctx, Click click) {
    if (!click.top()) {
      return Verdict.HANDLED;
    }
    int slot = click.slot();
    switch (slot) {
      case SLOT_PREV -> {
        if (page > 0) {
          page--;
          repaint(ctx);
        }
        return Verdict.HANDLED;
      }
      case SLOT_NEXT -> {
        List<Reward> rewards = RewardPools.rewards(pool);
        if ((page + 1) * PER_PAGE < rewards.size()) {
          page++;
          repaint(ctx);
        }
        return Verdict.HANDLED;
      }
      case SLOT_ADD -> {
        add(ctx);
        return Verdict.HANDLED;
      }
      default -> {
      }
    }

    if (slot < CONTENT_FROM || slot > CONTENT_TO) {
      return Verdict.HANDLED;
    }
    int index = page * PER_PAGE + (slot - CONTENT_FROM);
    List<Reward> rewards = RewardPools.rewards(pool);
    if (index >= rewards.size()) {
      return Verdict.HANDLED;
    }
    if (click.shift() && click.right()) {
      rewards.remove(index);
      RewardPools.saveRewards(pool, rewards);
      repaint(ctx);
      return Verdict.HANDLED;
    }
    PageArbiter.get().open(click.player(), new EntroprixRewardPage(pool, index),
        PagePriorityEnum.INSTANT);
    return Verdict.HANDLED;
  }

  /** 新增一条空奖励，并直接进它的详情页 */
  private void add(IPageContext ctx) {
    List<Reward> rewards = RewardPools.rewards(pool);
    Reward reward = new Reward(i18n.tr("entroprix.editor.new_reward"), 1, 0);
    rewards.add(reward);
    if (!RewardPools.saveRewards(pool, rewards)) {
      return;
    }
    int index = rewards.size() - 1;
    page = index / PER_PAGE;
    repaint(ctx);
    Player player = ctx.player();
    if (player != null) {
      PageArbiter.get().open(player, new EntroprixRewardPage(pool, index),
          PagePriorityEnum.INSTANT);
    }
  }
}
