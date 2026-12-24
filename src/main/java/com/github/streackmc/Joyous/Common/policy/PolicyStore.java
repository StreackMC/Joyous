package com.github.streackmc.Joyous.Common.policy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.UUID;

import javax.annotation.Nullable;

import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.StreackLib.types.SConfig;

/**
 * 协议阅读状态的持久化
 * <p>
 * 存在插件数据目录下的 {@code models/Common/policyhelper.yml}，形如：
 * <pre>
 * accepted:
 *   &lt;uuid&gt;: true
 * </pre>
 * 不放在玩家 PDC 里，是因为 {@code /updatepolicy} 要能一次性清空所有玩家（含离线玩家）；
 * 离线玩家的 PDC 无法从服务端改写，而这份文件清空后他们下次上线自然会重新弹窗。
 *
 * @author Neonai
 * @author kdxiaoyi
 * @since 0.4.3
 */
final class PolicyStore {

  private static final String ROOT = "accepted";

  @Nullable
  private static volatile SConfig store;

  private PolicyStore() {
  }

  /** 打开（或新建）状态文件 */
  static void init(Path file) {
    try {
      if (file.getParent() != null) {
        Files.createDirectories(file.getParent());
      }
      // 文件不存在时构造器会得到一份空缓存，首次同意时写入即可
      SConfig conf = new SConfig(file, SConfig.TYPES.YAMLc);
      conf.setWriteMode(SConfig.WRITE_MODE.INERTIA);
      store = conf;
    } catch (Exception e) {
      store = null;
      jlogger.err("policyhelper 无法打开状态文件 %s：%s", file, e.getLocalizedMessage(), e);
    }
  }

  /** 该玩家是否已经同意 */
  static boolean isAccepted(UUID playerId) {
    SConfig conf = store;
    if (conf == null || playerId == null) {
      return false;
    }
    return conf.getSection(ROOT).containsKey(playerId.toString());
  }

  /** 记一次同意 */
  static void accept(UUID playerId) {
    SConfig conf = store;
    if (conf == null || playerId == null) {
      return;
    }
    try {
      conf.putBoolean(ROOT + "." + playerId, true);
      conf.save();
    } catch (Exception e) {
      jlogger.err("policyhelper 无法写入阅读状态：%s", e.getLocalizedMessage(), e);
    }
  }

  /** 重置单个玩家 */
  static void reset(UUID playerId) {
    SConfig conf = store;
    if (conf == null || playerId == null) {
      return;
    }
    try {
      conf.remove(ROOT + "." + playerId);
      conf.save();
    } catch (Exception e) {
      jlogger.err("policyhelper 无法重置阅读状态：%s", e.getLocalizedMessage(), e);
    }
  }

  /** 重置所有玩家（含离线） */
  static void resetAll() {
    SConfig conf = store;
    if (conf == null) {
      return;
    }
    try {
      conf.putSection(ROOT, new LinkedHashMap<>());
      conf.save();
    } catch (Exception e) {
      jlogger.err("policyhelper 无法清空阅读状态：%s", e.getLocalizedMessage(), e);
    }
  }
}
