package com.github.streackmc.Joyous.Common;

import java.io.FileNotFoundException;
import java.nio.file.Path;

import org.bukkit.Bukkit;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.Joyous.PermDef;
import com.github.streackmc.Joyous.Common.limiter.InvCraftListener;
import com.github.streackmc.Joyous.Common.limiter.NbtCustomData;
import com.github.streackmc.Joyous.Common.limiter.UsingPreventListener;
import com.github.streackmc.Joyous.Common.policy.PolicyHelper;
import com.github.streackmc.Joyous.Common.policy.PolicyListener;
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.Joyous.utils.model_abstract.JoyousModel;
import com.github.streackmc.StreackLib.types.SConfig;

public class CommonMain extends JoyousModel {
  public String MODEL_NAME() {
    return "Common";
  }

  public CommonMain() {
  };

  private static volatile Path CONF_PATH = Joyous.dataPath.toPath().resolve(NAMES.CONF_FILE);

  public static final class NAMES {
    public static final String CONF_FILE = "models/Common.yml";
    /** 协议阅读状态存档（已同意的玩家 UUID 列表） */
    public static final String POLICY_FILE = "models/Common/policyhelper.yml";
    public static final String CMD_PERMISSION_PREFIX = "joyous.commands.common.";
    public static final String PERMISSION_PREFIX = "joyous.common.";

    public static String PERMISSION_PREFIX(String txt) {
      return PERMISSION_PREFIX + txt;
    }

    public static String CMD_PERMISSION_PREFIX(String txt) {
      return CMD_PERMISSION_PREFIX + txt;
    }
  }

  // 服务实例
  public static volatile CommonPhapi PlaceholderService = new CommonPhapi();
  public static volatile CommonCmd CommandService = new CommonCmd();

  // 配置数据
  public static volatile SConfig conf = null;

  // ------------------------------------------------------------------------
  // 生命周期
  // ------------------------------------------------------------------------

  @Override
  public void onEnable() throws FileNotFoundException, Exception {
    // 载入配置文件
    if (!Joyous.requireFileAndCheck(NAMES.CONF_FILE, NAMES.CONF_FILE, null)) {
      throw new FileNotFoundException("无法找到文件" + CONF_PATH);
    }
    conf = new SConfig(Joyous.dataPath.toPath().resolve(NAMES.CONF_FILE), SConfig.TYPES.YAML);
    conf.setAutoReload(true);

    // 注册权限：默认放行，仅「显式拒绝」才禁用背包合成（见 InvCraftListener）
    Joyous.addPermissions(PermDef.all(NAMES.PERMISSION_PREFIX("invcraft"), "使用背包 2x2 合成方格"));

    // 注册事件监听
    // · InvCraftListener：背包 2x2 合成的权限限制
    // · UsingPreventListener：按 custom_data 拦截物品放进工作方块 / 参与合成
    // · PolicyListener：玩家上线时弹出用户协议阅读框
    Bukkit.getPluginManager().registerEvents(new InvCraftListener(), Joyous.plugin);
    Bukkit.getPluginManager().registerEvents(new UsingPreventListener(), Joyous.plugin);
    Bukkit.getPluginManager().registerEvents(new PolicyListener(), Joyous.plugin);

    // 协议阅读状态存档
    PolicyHelper.init(Joyous.dataPath.toPath().resolve(NAMES.POLICY_FILE));

    // 说明 custom_data 的读取能力：装了 NBTAPI 才能看到 custom_data 顶层键
    jlogger.info("custom_data 读取模式：%s",
        NbtCustomData.isAvailable()
            ? "Item-NBT-API（顶层键 + PublicBukkitValues）"
            : "PDC 回退（仅 PublicBukkitValues）");

    // 注册服务
    Joyous.PlaceholderService.registerParser(PlaceholderService);
    CommandService.register();

    // 执行 macOS 修复
    if (Joyous.conf.getBoolean("no-dock-icon-on-macos", false)
        && (System.getProperty("os.name").toLowerCase().contains("mac"))
        || System.getProperty("os.name").toLowerCase().contains("darwin")) {
      try {
        System.setProperty("apple.awt.UIElement", "true");
      } catch (Exception e) {
        jlogger.warn("无法隐藏 macOS Dock 图标：", e);
      }
    }
  }

  @Override
  public void onDisable() {
    Joyous.PlaceholderService.unregisiterParser(PlaceholderService);
    PlaceholderService = null;
  }
}