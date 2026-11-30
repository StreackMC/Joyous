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
import com.github.streackmc.Joyous.utils.interact.input.ChatPrompt;
import com.github.streackmc.Joyous.utils.interact.Text;

import net.kyori.adventure.text.Component;

/**
 * 单条奖励的编辑页
 * <p>
 * 编辑的是一份<b>工作副本</b>：进来时从配置复制一份，所有改动只落在副本上，
 * 只有按「保存」才写回文件。因此按 ESC 走人等于什么都没改。
 * <p>
 * 指令用聊天栏改（多条用 {@code |} 分隔），物品用专门的暂存页改（直接把背包里的物品登记进去）。
 *
 * @author Neonai
 * @since 0.4.1
 */
final class EntroprixRewardPage extends AbstractGuiPage {

  static final String KEY = "entroprix.editor.reward";

  private static final int SLOT_PREVIEW = 49;
  private static final int SLOT_SAVE = 45;
  private static final int SLOT_CANCEL = 53;

  private final String pool;
  private final int index;
  private final Reward reward;

  EntroprixRewardPage(String pool, int index) {
    this.pool = pool;
    this.index = index;
    List<Reward> list = RewardPools.rewards(pool);
    this.reward = index >= 0 && index < list.size() ? list.get(index).copy() : new Reward("", 1, 0);
  }

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String purpose() {
    return pool + "#" + index;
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
    return Canvas.title(viewer, i18n.tr("entroprix.editor.reward_title", pool, index + 1));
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
    for (int i = 0; i < 9; i++) {
      canvas.set(i, separator(viewer));
    }
    for (int i = 27; i < 45; i++) {
      canvas.set(i, separator(viewer));
    }
    for (int i = 45; i < 54; i++) {
      canvas.set(i, separator(viewer));
    }

    canvas.set(10, Canvas.button(Material.NAME_TAG, i18n.tr("entroprix.editor.field.name"),
        List.of(i18n.tr("entroprix.editor.value", display(viewer, reward.name())),
            i18n.tr("entroprix.editor.field.name_hint"))));
    canvas.set(12, Canvas.button(Material.REDSTONE, i18n.tr("entroprix.editor.field.rate"),
        List.of(i18n.tr("entroprix.editor.value", reward.rate()),
            i18n.tr("entroprix.editor.field.rate_hint"))));
    canvas.set(14, Canvas.button(Material.DRAGON_BREATH, i18n.tr("entroprix.editor.field.kind"),
        List.of(i18n.tr("entroprix.editor.value", EntroprixConf.kindLabel(reward.kind())),
            i18n.tr("entroprix.editor.field.kind_hint"))));
    canvas.set(16, Canvas.button(Material.ITEM_FRAME, i18n.tr("entroprix.editor.field.icon"),
        List.of(i18n.tr("entroprix.editor.value",
            reward.icon() == null ? i18n.tr("entroprix.editor.auto") : reward.icon()),
            i18n.tr("entroprix.editor.field.icon_hint"))));

    canvas.set(20, Canvas.button(Material.COMMAND_BLOCK, i18n.tr("entroprix.editor.field.cmd"),
        List.of(i18n.tr("entroprix.editor.value", reward.cmd().size()),
            i18n.tr("entroprix.editor.field.cmd_hint"),
            i18n.tr("entroprix.editor.field.cmd_sep"))));
    canvas.set(22, Canvas.button(Material.CHEST, i18n.tr("entroprix.editor.field.item"),
        List.of(i18n.tr("entroprix.editor.value", reward.items().size()),
            i18n.tr("entroprix.editor.field.item_hint"))));
    canvas.set(24, Canvas.button(Material.BELL, i18n.tr("entroprix.editor.field.advancement"),
        List.of(i18n.tr("entroprix.editor.value", advancementLabel()),
            i18n.tr("entroprix.editor.field.advancement_hint"))));

    canvas.set(SLOT_SAVE, Canvas.button(Material.EMERALD, i18n.tr("entroprix.editor.save"),
        List.of(i18n.tr("entroprix.editor.save_hint"))));
    canvas.set(SLOT_PREVIEW, Canvas.button(Material.ENDER_EYE, i18n.tr("entroprix.editor.preview"),
        List.of(i18n.tr("entroprix.editor.preview_hint"))));
    canvas.set(SLOT_CANCEL, Canvas.button(Material.BARRIER, i18n.tr("entroprix.editor.cancel"),
        List.of(i18n.tr("entroprix.editor.cancel_hint"))));
  }

  private String advancementLabel() {
    Boolean value = reward.advancement();
    if (value == null) {
      return i18n.tr("entroprix.editor.inherit");
    }
    return value ? i18n.tr("entroprix.editor.on") : i18n.tr("entroprix.editor.off");
  }

  /** 空值显示成「-」，其余先解析颜色码与 PAPI，避免颜色码被当成字面量显示 */
  private static String display(Player viewer, String text) {
    return text == null || text.isBlank() ? "-" : Text.resolve(viewer, text);
  }

  private static ItemStack separator(Player viewer) {
    return EntroprixPane.separator(viewer);
  }

  // ──────────────────────────────────────────────
  // 点击
  // ──────────────────────────────────────────────

  @Override
  public Verdict onClick(IPageContext ctx, Click click) {
    if (!click.top()) {
      return Verdict.HANDLED;
    }
    Player player = click.player();
    switch (click.slot()) {
      case 10 -> {
        chat(ctx, i18n.tr("entroprix.editor.field.name"), reward.name(), value -> {
          reward.name(value);
          repaintVisible(player);
        });
        return Verdict.HANDLED;
      }
      case 12 -> {
        chat(ctx, i18n.tr("entroprix.editor.field.rate"), String.valueOf(reward.rate()), value -> {
          try {
            reward.rate(Integer.parseInt(value.trim()));
          } catch (NumberFormatException ignored) {
            // 输入不是数字：保持原值
          }
          repaintVisible(player);
        });
        return Verdict.HANDLED;
      }
      case 14 -> {
        reward.guarantee((reward.guarantee() + 1) % 3);
        repaint(ctx);
        return Verdict.HANDLED;
      }
      case 16 -> {
        chat(ctx, i18n.tr("entroprix.editor.field.icon"),
            reward.icon() == null ? "" : reward.icon(), value -> {
              reward.icon("unset".equalsIgnoreCase(value.trim()) ? null : value);
              repaintVisible(player);
            });
        return Verdict.HANDLED;
      }
      case 20 -> {
        chat(ctx, i18n.tr("entroprix.editor.field.cmd"), String.join(" | ", reward.cmd()), value -> {
          List<String> parsed = new ArrayList<>();
          for (String part : value.split("\\|")) {
            String cmd = part.trim();
            while (cmd.startsWith("/")) {
              cmd = cmd.substring(1).trim();
            }
            if (!cmd.isEmpty()) {
              parsed.add(cmd);
            }
          }
          reward.cmd().clear();
          reward.cmd().addAll(parsed);
          repaintVisible(player);
        });
        return Verdict.HANDLED;
      }
      case 22 -> {
        PageArbiter.get().open(player, new EntroprixItemEditPage(reward), PagePriorityEnum.INSTANT);
        return Verdict.HANDLED;
      }
      case 24 -> {
        Boolean current = reward.advancement();
        reward.advancement(current == null ? Boolean.TRUE : (current ? Boolean.FALSE : null));
        repaint(ctx);
        return Verdict.HANDLED;
      }
      case SLOT_SAVE -> {
        save(player);
        ctx.close();
        return Verdict.HANDLED;
      }
      case SLOT_PREVIEW -> {
        if (!reward.items().isEmpty()) {
          RewardSearchController.open(player, List.of(reward.copy()), true);
        }
        return Verdict.HANDLED;
      }
      case SLOT_CANCEL -> {
        ctx.close();
        return Verdict.HANDLED;
      }
      default -> {
        return Verdict.HANDLED;
      }
    }
  }

  /** 打开一个聊天输入，回调里改工作副本 */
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

  /** 输入页回来后重画（拿不到 ctx 的场合，走仲裁器确认本页仍在显示） */
  private void repaintVisible(Player player) {
    if (player == null) {
      return;
    }
    IPageContext ctx = PageArbiter.get().visible(player);
    if (ctx != null && ctx.page() == this) {
      repaint(ctx);
    }
  }

  /** 写回配置 */
  private void save(Player player) {
    List<Reward> list = RewardPools.rewards(pool);
    if (index < 0 || index > list.size()) {
      return;
    }
    if (index == list.size()) {
      list.add(reward);
    } else {
      list.set(index, reward);
    }
    if (RewardPools.saveRewards(pool, list)) {
      player.sendMessage(i18n.tr("entroprix.editor.saved"));
    }
  }
}
