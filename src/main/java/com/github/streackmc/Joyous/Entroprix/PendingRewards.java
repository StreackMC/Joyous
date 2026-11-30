package com.github.streackmc.Joyous.Entroprix;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.github.streackmc.Joyous.utils.i18n;
import com.github.streackmc.Joyous.utils.interact.Text;
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.StreackLib.types.SConfig;

/**
 * 「已抽到、但还没真正进到背包」的物品暂存
 * <p>
 * 搜索弹窗的设计前提是「关闭即视为已领取」，可服务器崩溃时根本没有关闭事件——
 * 所以弹窗一打开就把这批物品写进这里，正常领取后删掉；下次该玩家上线（或下次启动）时
 * 只要还留着记录，就直接补发。这样无论关界面、断线、重启还是崩溃，玩家都会拿到，
 * 而且不会因为「发了但没存住」而丢。
 * <p>
 * 记录按<b>会话</b>分行（{@code pending.<uuid>-<sessionId>}），不是按玩家覆盖写：
 * 同一个玩家十连抽、第二发又开了新弹窗时，两批物品必须各自独立，否则后一批会把前一批顶掉，
 * 接着两边各领一次就是复制。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class PendingRewards {

  private static final String ROOT = "pending";

  private static volatile SConfig store;

  private PendingRewards() {
  }

  /** 打开（或新建）暂存文件 */
  public static void init(Path file) {
    try {
      if (file.getParent() != null) {
        Files.createDirectories(file.getParent());
      }
      SConfig conf = new SConfig(file, SConfig.TYPES.YAMLc);
      conf.setWriteMode(SConfig.WRITE_MODE.INERTIA);
      try {
        conf.reload();
      } catch (Exception e) {
        // 文件不存在或内容损坏：留一个空的配置对象照样能写，别把功能整个关掉
        jlogger.warn("Entroprix 读取待发放存档失败（将按空存档处理）：%s", e.getLocalizedMessage(), e);
      }
      store = conf;
    } catch (Exception e) {
      store = null;
      jlogger.err("Entroprix 无法打开待发放存档 %s：%s", file, e.getLocalizedMessage(), e);
    }
  }

  private static String key(UUID playerId, String sessionId) {
    return ROOT + "." + playerId + "-" + sessionId;
  }

  /** 记下一批待发放物品 */
  public static void put(UUID playerId, String sessionId, List<ItemStack> items) {
    SConfig conf = store;
    if (conf == null || playerId == null || sessionId == null || items == null || items.isEmpty()) {
      return;
    }
    try {
      conf.putList(key(playerId, sessionId), new ArrayList<Object>(encode(items)));
      conf.save();
    } catch (Exception e) {
      jlogger.err("Entroprix 无法写入待发放存档：%s", e.getLocalizedMessage(), e);
    }
  }

  /** 取走并清除某一批 */
  public static List<ItemStack> take(UUID playerId, String sessionId) {
    SConfig conf = store;
    if (conf == null || playerId == null || sessionId == null) {
      return List.of();
    }
    String key = key(playerId, sessionId);
    try {
      List<String> rows = conf.getListOfString(key, List.of());
      if (rows.isEmpty()) {
        return List.of();
      }
      conf.remove(key);
      conf.save();
      return decode(rows);
    } catch (Exception e) {
      jlogger.err("Entroprix 无法读取待发放存档：%s", e.getLocalizedMessage(), e);
      return List.of();
    }
  }

  /** 补发该玩家所有没发完的批次（上线时调用）；没有记录就什么都不做 */
  public static void deliver(Player player) {
    SConfig conf = store;
    if (conf == null || player == null) {
      return;
    }
    UUID playerId = player.getUniqueId();
    String prefix = playerId + "-";
    List<ItemStack> all = new ArrayList<>();
    List<String> keys = new ArrayList<>();
    for (String raw : conf.getSection(ROOT).keySet()) {
      if (raw != null && raw.startsWith(prefix)) {
        keys.add(raw);
      }
    }
    if (keys.isEmpty()) {
      return;
    }
    try {
      for (String raw : keys) {
        all.addAll(decode(conf.getListOfString(ROOT + "." + raw, List.of())));
        conf.remove(ROOT + "." + raw);
      }
      conf.save();
    } catch (Exception e) {
      jlogger.err("Entroprix 无法清除待发放存档：%s", e.getLocalizedMessage(), e);
      return;
    }
    if (all.isEmpty()) {
      return;
    }
    for (ItemStack item : all) {
      for (ItemStack rest : player.getInventory().addItem(item).values()) {
        player.getWorld().dropItemNaturally(player.getLocation(), rest);
      }
    }
    player.sendMessage(Text.legacy(i18n.tr("entroprix.gui.pending", all.size())));
  }

  // ──────────────────────────────────────────────
  // 序列化
  // ──────────────────────────────────────────────

  private static List<String> encode(List<ItemStack> items) {
    List<String> rows = new ArrayList<>(items.size());
    for (ItemStack item : items) {
      if (item == null || item.getType().isAir()) {
        continue;
      }
      rows.add(Base64.getEncoder().encodeToString(item.serializeAsBytes()));
    }
    return rows;
  }

  private static List<ItemStack> decode(List<String> rows) {
    List<ItemStack> items = new ArrayList<>(rows.size());
    for (String row : rows) {
      if (row == null || row.isBlank()) {
        continue;
      }
      try {
        items.add(ItemStack.deserializeBytes(Base64.getDecoder().decode(row)));
      } catch (Exception e) {
        jlogger.warn("Entroprix 跳过一条无法解析的待发放物品：%s", e.getLocalizedMessage(), e);
      }
    }
    return items;
  }
}
