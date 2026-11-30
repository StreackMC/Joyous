package com.github.streackmc.Joyous.Entroprix;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.StreackLib.types.SConfig;

/**
 * 卡池与奖励的读写
 * <p>
 * 唯一的配置入口：读用它、写也用它（编辑界面保存时）。写入采用「整段 section 覆盖」而不是
 * 逐个键 {@code put}，因为池名本身就是路径的一段，逐键写会把「池名里有没有点」这种细节
 * 漏到调用方。
 * <p>
 * ⚠️ {@link SConfig} 写盘会重排整个文件、<b>注释不保留</b>。所以游戏内编辑保存之后，
 * {@code models/Entroprix.yml} 里的说明性注释会消失——这是该库的既有行为，不是 bug。
 *
 * @author Neonai
 * @since 0.4.1
 */
public final class RewardPools {

  private RewardPools() {
  }

  /** 全部池名 */
  public static List<String> names() {
    SConfig conf = EntroprixMain.poolList;
    if (conf == null) {
      return List.of();
    }
    return new ArrayList<>(conf.getSection("pools").keySet());
  }

  public static boolean exists(String pool) {
    return pool != null && !pool.isBlank() && names().contains(pool);
  }

  /** 池绑定的保底名；未配置返回 null */
  public static String guaranteeOf(String pool) {
    SConfig conf = EntroprixMain.poolList;
    if (conf == null || pool == null) {
      return null;
    }
    Object raw = conf.getSection("pools." + pool).get("guarantee");
    return raw == null ? null : raw.toString();
  }

  /** 读一个池的全部奖励（含 v1 兼容） */
  public static List<Reward> rewards(String pool) {
    SConfig conf = EntroprixMain.poolList;
    if (conf == null || pool == null) {
      return List.of();
    }
    Object raw = conf.getSection("pools." + pool).get("rewards");
    if (!(raw instanceof List<?> list)) {
      return Collections.emptyList();
    }
    List<Reward> rewards = new ArrayList<>(list.size());
    for (Object row : list) {
      if (row instanceof Map<?, ?> map) {
        rewards.add(Reward.fromMap(map));
      }
    }
    return rewards;
  }

  /**
   * 覆盖写入一个池的奖励列表
   *
   * @return 是否写入成功
   */
  public static boolean saveRewards(String pool, List<Reward> rewards) {
    SConfig conf = EntroprixMain.poolList;
    if (conf == null) {
      return false;
    }
    if (pool == null || pool.isBlank() || pool.indexOf('.') >= 0) {
      jlogger.warn("Entroprix 拒绝写入卡池 [%s]：池名不能为空或包含点号", String.valueOf(pool));
      return false;
    }
    if (!exists(pool)) {
      jlogger.warn("Entroprix 拒绝写入卡池 [%s]：配置里不存在这个池", pool);
      return false;
    }

    List<Object> rows = new ArrayList<>(rewards.size());
    for (Reward reward : rewards) {
      rows.add(reward.toMap());
    }

    Map<String, Object> section = new LinkedHashMap<>(conf.getSection("pools." + pool));
    section.put("rewards", rows);
    try {
      conf.putSection("pools." + pool, section);
      conf.save();
      return true;
    } catch (Exception e) {
      jlogger.err("Entroprix 无法保存卡池 [%s] 的奖励：%s", pool, e.getLocalizedMessage(), e);
      return false;
    }
  }
}
