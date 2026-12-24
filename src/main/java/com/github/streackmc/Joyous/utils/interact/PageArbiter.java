package com.github.streackmc.Joyous.utils.interact;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.utils.interact.chestui.GuiRouter;
import com.github.streackmc.Joyous.utils.interact.input.ChatInput;
import com.github.streackmc.Joyous.utils.jlogger;

/**
 * 页面仲裁器：每玩家一份页面队列
 * <p>
 * 负责「给玩家看什么、剩下的怎么排队、被挤下去的怎么办」，不涉及界面绘制与事件路由。
 *
 * <h2>四种优先度</h2>
 * <table border="1">
 *   <caption>对当前页 / 队列 / 生命周期的影响</caption>
 *   <tr><th>优先度</th><th>当前页面</th><th>队列</th><th>钩子</th></tr>
 *   <tr><td>{@link PagePriorityEnum#INSTANT}</td><td>挂起并压回队头</td><td>当前页插到队头</td>
 *       <td>onSuspend</td></tr>
 *   <tr><td>{@link PagePriorityEnum#REPLACE}</td><td>终止</td><td>不变</td><td>onDetach(REPLACED)</td></tr>
 *   <tr><td>{@link PagePriorityEnum#NORMAL}</td><td>不变</td><td>追加队尾</td><td>无</td></tr>
 *   <tr><td>{@link PagePriorityEnum#INSERT}</td><td>不变</td><td>插到队头</td><td>无</td></tr>
 * </table>
 *
 * <h2>状态转移</h2>
 * <pre>
 * PENDING ──出队显示──▶ VISIBLE ──INSTANT(可保留)──▶ SUSPENDED
 *    │                    │                            │
 *    │                    │REPLACE/关闭/退出           │轮到它
 *    ▼                    ▼                            ▼
 * DETACHED ◀──────────────┴────────────────────── VISIBLE(经 onResume)
 * </pre>
 *
 * <h2>几条硬规则</h2>
 * <ul>
 *   <li><b>当前界面立即关闭</b>：{@code INSTANT}/{@code REPLACE} 对当前页的处置在调用时就执行；
 *       新页面的显示统一延后一 tick（避免在自己处理的点击事件里开界面）。</li>
 *   <li><b>同帧多条立即类请求按提交时刻由旧到新依次应用</b>，每条都完整走完自己的转移，
 *       先显示的可能只活 0 帧，但钩子照常成对执行。不做静默合并——那会让钩子配对不可预测。</li>
 *   <li><b>重入</b>：转移过程中再次 {@link #open} 只入待办，当前转移收尾后处理；
 *       单轮最多 32 次转移，超出则丢弃剩余并告警。</li>
 *   <li><b>去重</b>：同一玩家下 {@code (key, purpose)} 相同即视为重复，忽略新请求并返回既有句柄。</li>
 *   <li><b>不可保留</b>：{@code INSTANT} 遇到 {@link IJoyousPage#keepable()} 为 false 的当前页时
 *       降级为 {@code REPLACE}，只写日志（含玩家与双方页面的 key/purpose），不打扰玩家。</li>
 * </ul>
 *
 * @author Neonai
 * @since 0.4.0
 */
public final class PageArbiter implements Listener {

  private static final PageArbiter INSTANCE = new PageArbiter();

  /** 清扫任务间隔（秒） */
  private static final long SWEEP_SECONDS = 60L;

  private final Map<UUID, PlayerPages> states = new ConcurrentHashMap<>();

  /** 页面显示/隐藏的旁路观察者（聊天栏输入靠它发提示） */
  private final List<IPageObserver> observers = new CopyOnWriteArrayList<>();

  /** 交给 {@link PlayerPages} 的事件出口；所有玩家的状态机共用这一份 */
  private final PlayerPages.Events events = new PlayerPages.Events() {
    @Override
    public void shown(PageEntry entry) {
      for (IPageObserver observer : observers) {
        try {
          observer.onPageShown(entry);
        } catch (Exception e) {
          jlogger.warning("页面观察者 %s 处理显示通知时出错：%s",
              observer.getClass().getSimpleName(), entry.describe(), e);
        }
      }
    }

    @Override
    public void hidden(PageEntry entry) {
      for (IPageObserver observer : observers) {
        try {
          observer.onPageHidden(entry);
        } catch (Exception e) {
          jlogger.warning("页面观察者 %s 处理隐藏通知时出错：%s",
              observer.getClass().getSimpleName(), entry.describe(), e);
        }
      }
    }
  };

  @Nullable
  private volatile Plugin plugin;
  private volatile boolean installed;

  private PageArbiter() {
  }

  /** 全局实例 */
  public static PageArbiter get() {
    return INSTANCE;
  }

  /**
   * 接入 Bukkit：注册退出监听与清扫任务
   * <p>
   * 建议在插件启用阶段调用一次；若忘记调用，首次 {@link #open} 时会尝试用
   * {@code Joyous.plugin} 自动接入，仍失败则抛出异常（早暴露胜过静默失效）。
   *
   * @param plugin 宿主插件
   */
  public synchronized void install(Plugin plugin) {
    if (installed) {
      return;
    }
    this.plugin = Objects.requireNonNull(plugin, "plugin");
    Bukkit.getPluginManager().registerEvents(this, plugin);
    Bukkit.getPluginManager().registerEvents(new GuiRouter(this), plugin);
    ChatInput chatInput = new ChatInput(this);
    Bukkit.getPluginManager().registerEvents(chatInput, plugin);
    addObserver(chatInput);
    long period = 20L * SWEEP_SECONDS;
    Bukkit.getScheduler().runTaskTimer(plugin, this::sweep, period, period);
    installed = true;
    jlogger.info("页面仲裁器已启用：队列上限 %s 条，排队过期 %s 分钟",
        PlayerPages.MAX_QUEUED, PlayerPages.PENDING_TTL_MS / 60000L);
  }

  /**
   * 请求显示一个页面
   *
   * @param player   目标玩家
   * @param page     页面
   * @param priority 优先度
   * @return 句柄；若 {@code (key, purpose)} 已在栈中，返回既有的那一个
   */
  public IPageHandle open(Player player, IJoyousPage page, PagePriorityEnum priority) {
    Objects.requireNonNull(player, "player");
    Objects.requireNonNull(page, "page");
    Objects.requireNonNull(priority, "priority");
    ensureInstalled();

    if (!Bukkit.isPrimaryThread()) {
      // 异步调用（例如聊天事件里）统一转主线程，句柄先占位再回填
      DeferredHandle deferred = new DeferredHandle(page);
      Bukkit.getScheduler().runTask(plugin, () -> {
        IPageHandle real = stateOf(player).open(page, priority);
        deferred.bind(real);
      });
      return deferred;
    }
    return stateOf(player).open(page, priority);
  }

  /**
   * 结束某玩家指定 key 的页面（含排队中的）
   *
   * @param purpose 指定目的可精确定位；null 表示该 key 的全部目的
   * @return 结束的条目数量
   */
  public int close(Player player, String key, @Nullable String purpose) {
    ensureInstalled();
    PlayerPages state = states.get(player.getUniqueId());
    return state == null ? 0 : state.closeAll(key, purpose);
  }

  /**
   * 结束所有玩家身上指定 key 的页面
   * <p>
   * 模块停用时用：只清自己那类页面，不打扰其它模块的页面与队列。
   *
   * @param purpose 指定目的可精确定位；null 表示该 key 的全部目的
   * @return 结束的条目数量
   */
  public int closeAll(String key, @Nullable String purpose) {
    int closed = 0;
    for (PlayerPages state : states.values()) {
      closed += state.closeAll(key, purpose);
    }
    return closed;
  }

  /** 结束该玩家所有页面 */
  public void clear(Player player, DetachReasonEnum why) {
    PlayerPages state = states.remove(player.getUniqueId());
    if (state != null) {
      state.clear(why);
    }
  }

  /**
   * 当前正在显示的页面
   * <p>
   * 供事件路由使用；页面终止或玩家没有页面时返回 null。
   */
  @Nullable
  public IPageContext visible(Player player) {
    PlayerPages state = states.get(player.getUniqueId());
    return state == null ? null : state.visibleEntry();
  }

  /** 诊断用：当前玩家的页面栈快照 */
  public String describe(Player player) {
    PlayerPages state = states.get(player.getUniqueId());
    return state == null ? "（无页面）" : state.describe();
  }

  /**
   * 停服：清空所有玩家并停止清扫
   * <p>
   * 观察者也要一并摘掉：它持有 {@code ChatInput} 实例（内含超时任务表），
   * 若插件被禁用后重新启用，旧的观察者会继续收到通知，与新实例一起重复发提示。
   */
  public synchronized void shutdown() {
    for (PlayerPages state : states.values()) {
      state.clear(DetachReasonEnum.SHUTDOWN);
    }
    states.clear();
    observers.clear();
    installed = false;
    plugin = null;
  }

  /**
   * 注册一个页面观察者
   * <p>
   * 用于「需要在页面显示时做点什么」的旁路组件（聊天栏输入靠它发提示）。
   * 重复注册同一实例不会重复回调。
   *
   * @param observer 观察者
   */
  public void addObserver(IPageObserver observer) {
    if (observer != null && !observers.contains(observer)) {
      observers.add(observer);
    }
  }

  /** 注销观察者 */
  public void removeObserver(IPageObserver observer) {
    observers.remove(observer);
  }

  // ──────────────────────────────────────────────
  // 内部
  // ──────────────────────────────────────────────

  private PlayerPages stateOf(Player player) {
    return states.computeIfAbsent(player.getUniqueId(),
        id -> new PlayerPages(player, new PlayerPages.Ticker() {
          @Override
          public void schedule(Runnable task) {
            PageArbiter.this.schedule(task);
          }

          @Override
          public void scheduleLater(Runnable task, long ticks) {
            PageArbiter.this.scheduleLater(task, ticks);
          }
        }, Bukkit::isPrimaryThread, events));
  }

  private void schedule(Runnable task) {
    Plugin host = plugin;
    if (host == null || !host.isEnabled()) {
      // 插件正在停用（或尚未接入）：就地执行，避免「已标记 scheduled 但任务永不运行」把队列卡死
      task.run();
      return;
    }
    Bukkit.getScheduler().runTask(host, task);
  }

  private void scheduleLater(Runnable task, long ticks) {
    Plugin host = plugin;
    if (host == null || !host.isEnabled()) {
      // 插件停用后页面都会被清空；这里不能就地执行，否则重试会同步递归
      return;
    }
    Bukkit.getScheduler().runTaskLater(host, task, ticks);
  }

  private void sweep() {
    for (Map.Entry<UUID, PlayerPages> e : states.entrySet()) {
      PlayerPages state = e.getValue();
      if (Bukkit.getPlayer(e.getKey()) == null) {
        // 退出事件没赶上（例如热重载）时的兜底
        state.clear(DetachReasonEnum.QUIT);
        states.remove(e.getKey(), state);
        continue;
      }
      state.sweep();
    }
  }

  private void ensureInstalled() {
    if (installed) {
      return;
    }
    if (Joyous.plugin != null) {
      install(Joyous.plugin);
      return;
    }
    throw new IllegalStateException(
        "PageArbiter 尚未安装：请在插件启用阶段调用 PageArbiter.get().install(plugin)");
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onQuit(PlayerQuitEvent event) {
    PlayerPages state = states.remove(event.getPlayer().getUniqueId());
    if (state != null) {
      state.clear(DetachReasonEnum.QUIT);
    }
  }

  /**
   * 异步提交时的占位句柄
   * <p>
   * 在真正的条目建立之前，状态一律按 {@link PageStateEnum#PENDING} 报告；
   * 若在此之前就被 {@link #close()}，等条目建好后立刻收尾。
   */
  private static final class DeferredHandle implements IPageHandle {

    private final IJoyousPage page;
    private final String key;
    private final String purpose;
    private volatile IPageHandle delegate;
    private volatile boolean cancelled;

    DeferredHandle(IJoyousPage page) {
      this.page = page;
      this.key = page.key();
      String p = page.purpose();
      this.purpose = p == null ? "" : p;
    }

    void bind(IPageHandle handle) {
      this.delegate = handle;
      if (cancelled) {
        handle.close();
      }
    }

    @Override
    public String key() {
      return key;
    }

    @Override
    public String purpose() {
      return purpose;
    }

    @Override
    public IJoyousPage page() {
      IPageHandle handle = delegate;
      return handle != null ? handle.page() : page;
    }

    @Override
    public PageStateEnum state() {
      IPageHandle handle = delegate;
      if (handle != null) {
        return handle.state();
      }
      return cancelled ? PageStateEnum.DETACHED : PageStateEnum.PENDING;
    }

    @Override
    public boolean close() {
      IPageHandle handle = delegate;
      if (handle != null) {
        return handle.close();
      }
      cancelled = true;
      return true;
    }
  }
}
