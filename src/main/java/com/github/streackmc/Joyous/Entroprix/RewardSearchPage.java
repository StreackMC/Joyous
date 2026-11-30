package com.github.streackmc.Joyous.Entroprix;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.DetachReasonEnum;
import com.github.streackmc.Joyous.utils.interact.IPageContext;
import com.github.streackmc.Joyous.utils.interact.chestui.AbstractGuiPage;
import com.github.streackmc.Joyous.utils.interact.chestui.Canvas;
import com.github.streackmc.Joyous.utils.interact.chestui.Click;
import com.github.streackmc.Joyous.utils.interact.chestui.ClickPolicy;
import com.github.streackmc.Joyous.utils.interact.chestui.InteractContainerEnum;

import net.kyori.adventure.text.Component;

/**
 * 抽卡结果的搜索式弹窗
 * <p>
 * 固定 6 行，布局不随配置变化：
 * <pre>
 *   第 1 行        分隔条（材质见 display.chestui.separator）
 *   第 2~4 行      奖励格，共 27 格
 *   第 5 行        分隔条
 *   第 6 行        上一页 / 关闭 / 下一页，其余为分隔条
 * </pre>
 * 每个奖励格在打开时就开始倒计时，倒计时长短由该奖励所属档位决定；走完就显示奖励图标。
 * 打开 {@code display.chestui.jitter-mode: random} 后，每格的搜索时长与紧急窗口会在
 * {@code jitter-range} 范围内各自独立抖动；{@code display.chestui.auto-sort} 则决定
 * 进页面之前的排列顺序（大保底 → 小保底 → 普通）。
 * 占位物品（材质 / 文字颜色 / item_model）全部由 {@code display.chestui.placeholder} 与
 * {@code display.kinds.*} 声明，代码只决定「现在该用哪一档」。
 * <b>点击奖励格不做任何事</b>——奖励不看玩家点没点，关掉界面即视为全部领取。
 *
 * @author Neonai
 * @since 0.4.1
 */
final class RewardSearchPage extends AbstractGuiPage {

  static final String KEY = "entroprix.reward.search";

  /** 内容区首格 / 末格（第 2 行首格 ～ 第 4 行末格） */
  private static final int CONTENT_FROM = 9;
  private static final int CONTENT_TO = 35;
  /** 每页奖励数 */
  private static final int PER_PAGE = CONTENT_TO - CONTENT_FROM + 1;

  private static final int SLOT_PREV = 45;
  private static final int SLOT_CLOSE = 49;
  private static final int SLOT_NEXT = 53;

  private final List<Reward> rewards;
  private final boolean preview;
  private final String purpose;
  private final String sessionId;
  private final boolean[] revealed;
  private final long[] endsAt;
  /** 每格自己的揭晓时长（秒）：档位原值，可被 jitter-mode 抖动 */
  private final double[] durations;
  /** 每格自己的紧急窗口（秒）：全局值，可被 jitter-mode 独立抖动 */
  private final double[] urgentWindows;

  private int page;
  private int taskId = -1;
  private Player viewer;
  /** 每个槽位上一次真正写下去的「样子」，用来跳过没有变化的刷新 */
  private String[] lastFrames;

  RewardSearchPage(List<Reward> rewards, boolean preview, String sessionId) {
    this.rewards = List.copyOf(rewards);
    this.preview = preview;
    this.sessionId = sessionId;
    this.purpose = sessionId;
    int size = this.rewards.size();
    this.revealed = new boolean[size];
    this.endsAt = new long[size];
    this.durations = new double[size];
    this.urgentWindows = new double[size];
    double urgent = EntroprixConf.urgentSeconds();
    for (int i = 0; i < size; i++) {
      // 抖动每格各来一次，只在构造时算：恢复页面不会重新摇，免得倒计时忽长忽短
      this.durations[i] = EntroprixConf.jitter(this.rewards.get(i).kind().searchSeconds());
      this.urgentWindows[i] = EntroprixConf.jitter(urgent);
    }
  }

  // ──────────────────────────────────────────────
  // 页面外形
  // ──────────────────────────────────────────────

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String purpose() {
    return purpose;
  }

  /**
   * 关闭即结算，不能被「挂起后恢复」
   * <p>
   * 正式弹窗返回 false：别的页面用 INSTANT 打开我们时会降级成 REPLACE，
   * 也就是先结算再显示——比「悄悄挂起、等会儿再接着搜」更符合直觉。
   * 预览例外：它没有任何副作用，被挤下去就用常规的挂起/恢复。
   */
  @Override
  public boolean keepable() {
    return preview;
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
    return Canvas.title(viewer, EntroprixConf.title());
  }

  /** 整页独占：奖励只是展示，绝不允许被搬走 */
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
    // 分隔行：第 1 行与第 5 行
    for (int i = 0; i < 9; i++) {
      canvas.set(i, separator());
      canvas.set(36 + i, separator());
    }
    // 第 6 行：整行先铺分隔，再放三个按钮
    for (int i = 45; i < 54; i++) {
      canvas.set(i, separator());
    }

    int start = page * PER_PAGE;
    for (int i = 0; i < PER_PAGE; i++) {
      int index = start + i;
      if (index >= rewards.size()) {
        break;
      }
      canvas.set(CONTENT_FROM + i, itemOf(index, specOf(index, System.currentTimeMillis())));
    }

    canvas.set(SLOT_PREV, nav(hasPrev(), Material.ARROW, i18n.tr("entroprix.gui.prev")));
    canvas.set(SLOT_CLOSE, Canvas.button(Material.BARRIER, i18n.tr("entroprix.gui.close"),
        List.of(i18n.tr("entroprix.gui.close_hint"))));
    canvas.set(SLOT_NEXT, nav(hasNext(), Material.ARROW, i18n.tr("entroprix.gui.next")));

    lastFrames = new String[0];
  }

  private boolean hasPrev() {
    return page > 0;
  }

  private boolean hasNext() {
    return (page + 1) * PER_PAGE < rewards.size();
  }

  private ItemStack nav(boolean active, Material material, String name) {
    if (!active) {
      return separator();
    }
    return Canvas.button(material, name,
        List.of(i18n.tr("entroprix.gui.page", page + 1, pageCount())));
  }

  private int pageCount() {
    return Math.max(1, (rewards.size() + PER_PAGE - 1) / PER_PAGE);
  }

  /** 灰色玻璃板：分隔条与不可用按钮共用 */
  private ItemStack separator() {
    return EntroprixPane.separator(viewer);
  }

  /**
   * 某一格此刻的「样子描述」
   * <p>
   * 把它和物品构造分开：每帧都要判断「变化了没有」，但只有真的变了才需要造一件物品。
   * 已揭晓的格子用 {@code r<index>} 作为键——它的样子不会随时间变。
   */
  private record Spec(@Nullable Material material, @Nullable String name, String key,
      boolean revealed) {
  }

  /**
   * 算出某一格此刻该长什么样
   * <p>
   * 两态：已揭晓 → 奖励图标；倒计时中 → 占位玻璃板 + 剩余秒数。
   * 材质、文字颜色、模型全部来自配置，代码只负责「现在该用哪一档」。
   */
  private Spec specOf(int index, long now) {
    if (revealed[index]) {
      return new Spec(null, null, "r" + index, true);
    }
    Reward reward = rewards.get(index);
    RewardKind kind = reward.kind();
    long remain = Math.max(0L, endsAt[index] - now);
    double remainSeconds = remain / 1000.0;
    double urgentWindow = urgentWindows[index];
    boolean urgent = urgentWindow > 0 && remainSeconds <= urgentWindow;

    // 紧急阶段才升到 0.1s 精度：平时整秒变化，重复帧会被调用方丢掉
    String seconds = String.format(Locale.ROOT, urgent ? "%.1f" : "%.0f", remainSeconds);
    String name = EntroprixConf.searchingName(kind, urgent, seconds);
    Material material = urgent ? kind.glass() : EntroprixConf.placeholderMaterial();
    return new Spec(material, name, material.name() + "|" + name, false);
  }

  /** 按描述造出真正的物品 */
  private ItemStack itemOf(int index, Spec spec) {
    if (spec.revealed()) {
      return rewards.get(index).displayItem(viewer);
    }
    RewardKind kind = rewards.get(index).kind();
    return EntroprixPane.searching(kind, spec.material(), spec.name(),
        EntroprixConf.placeholderLore(), viewer);
  }

  // ──────────────────────────────────────────────
  // 点击
  // ──────────────────────────────────────────────

  @Override
  public Verdict onClick(IPageContext ctx, Click click) {
    if (!click.top()) {
      return Verdict.HANDLED;
    }
    switch (click.slot()) {
      case SLOT_PREV -> {
        if (hasPrev()) {
          page--;
          lastFrames = null;
          repaint(ctx);
        }
      }
      case SLOT_NEXT -> {
        if (hasNext()) {
          page++;
          lastFrames = null;
          repaint(ctx);
        }
      }
      case SLOT_CLOSE -> ctx.close();
      default -> {
        // 奖励格：无论是否已揭晓都不响应
      }
    }
    return Verdict.HANDLED;
  }

  // ──────────────────────────────────────────────
  // 生命周期
  // ──────────────────────────────────────────────

  @Override
  public void onAttach(IPageContext ctx) {
    // 先起表再交由基类开界面：否则第一帧会画成「0 秒」再被下一帧改掉
    viewer = ctx.player();
    startClock();
    super.onAttach(ctx);
  }

  @Override
  public void onResume(IPageContext ctx) {
    viewer = ctx.player();
    startClock();
    super.onResume(ctx);
  }

  @Override
  public void onSuspend(IPageContext ctx) {
    stopClock();
    super.onSuspend(ctx);
  }

  @Override
  public void onDetach(IPageContext ctx, DetachReasonEnum why) {
    stopClock();
    super.onDetach(ctx, why);
    RewardSearchController.finish(ctx.player(), rewards, preview, why, sessionId);
  }

  /** 打开（或恢复）时重新起表：所有还没揭晓的格子从这一刻开始重新计时 */
  private void startClock() {
    long now = System.currentTimeMillis();
    for (int i = 0; i < rewards.size(); i++) {
      if (!revealed[i]) {
        endsAt[i] = now + (long) (durations[i] * 1000.0);
      }
    }
    lastFrames = null;
    if (taskId != -1) {
      return;
    }
    long interval = EntroprixConf.updateIntervalTicks();
    taskId = org.bukkit.Bukkit.getScheduler()
        .runTaskTimer(Joyous.plugin, this::tick, interval, interval)
        .getTaskId();
  }

  private void stopClock() {
    if (taskId != -1) {
      org.bukkit.Bukkit.getScheduler().cancelTask(taskId);
      taskId = -1;
    }
  }

  /** 每帧只写「看起来变了」的格子 */
  private void tick() {
    Player player = viewer;
    Inventory view = inventory();
    if (player == null || !player.isOnline() || view == null) {
      stopClock();
      return;
    }
    long now = System.currentTimeMillis();
    int start = page * PER_PAGE;
    if (lastFrames == null || lastFrames.length != PER_PAGE) {
      lastFrames = new String[PER_PAGE];
    }
    for (int i = 0; i < PER_PAGE; i++) {
      int index = start + i;
      if (index >= rewards.size()) {
        break;
      }
      if (!revealed[index] && now >= endsAt[index]) {
        revealed[index] = true;
      }
      Spec spec = specOf(index, now);
      if (spec.key().equals(lastFrames[i])) {
        continue;
      }
      lastFrames[i] = spec.key();
      view.setItem(CONTENT_FROM + i, itemOf(index, spec));
    }
    // 直接写 Inventory 就足以同步给客户端；不要 updateInventory——它会把玩家背包整体重发，
    // 每两刻一次既浪费又容易和光标状态打架
  }
}
