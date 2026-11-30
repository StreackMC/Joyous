package com.github.streackmc.Joyous.JRedeem;

import java.io.FileNotFoundException;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.github.streackmc.Joyous.Joyous;
import com.github.streackmc.Joyous.JRedeem.data.Cdk;
import com.github.streackmc.Joyous.JRedeem.data.CdkStore;
import com.github.streackmc.Joyous.utils.jlogger;
import com.github.streackmc.Joyous.utils.model_abstract.JoyousModel;

/**
 * 兑换码主类
 *
 * @author kdxiaoyi
 * @author Neonai
 */
public class JRedeemMain extends JoyousModel {
  public String MODEL_NAME() {
    return "JRedeem";
  }

  public JRedeemMain() {
  };

  public static final class NAMES {
    public static final String CONF_FILE = "models/CDKs.json";
    public static final String LOG_FILE = "logs/JRedeem";
    public static final String PERMISSION_PREFIX = "joyous.redeem.";

    public static String PERMISSION_PREFIX(String txt) {
      return PERMISSION_PREFIX + txt;
    }
  }

  // 服务实例
  public static volatile JRedeemPlaceholder PlaceholderService = new JRedeemPlaceholder();
  public static volatile JRedeemCommand CommandService = new JRedeemCommand();

  // ------------------------------------------------------------------------
  // 生命周期
  // ------------------------------------------------------------------------

  @Override
  public void onEnable() throws Exception {
    if (!Joyous.requireFileAndCheck(NAMES.CONF_FILE, NAMES.CONF_FILE, null)) {
      throw new FileNotFoundException("无法找到文件 " + NAMES.CONF_FILE);
    }
    CdkStore.init(Joyous.dataPath.toPath().resolve(NAMES.CONF_FILE));
    if (CdkStore.loadFailed()) {
      jlogger.warn("JRedeem 兑换码文件载入失败：本次运行内兑换与新建都会被拒绝，请先修好 %s",
          CdkStore.file());
    }
    Joyous.PlaceholderService.registerParser(PlaceholderService);
    CommandService.register();
  }

  @Override
  public void onDisable() {
    // 每次改动都已落库，这里只是收尾；不能把 PlaceholderService 置 null，
    // 否则 /reload 之后 onEnable 会拿 null 去注册
    CdkStore.save();
    Joyous.PlaceholderService.unregisiterParser(PlaceholderService);
  }

  // ------------------------------------------------------------------------
  // 功能
  // ------------------------------------------------------------------------

  /**
   * 创建一个兑换码（编程接口，命令层请走 {@link RedeemService#create(String)}）
   *
   * @param name     已废弃：v2 结构里没有独立的「名字」字段，保留参数只为不破坏旧调用
   * @param key      指定口令；为 null / 空白则生成全大写 UUID v4
   * @param expireat 过期时间；null 表示永不过期
   * @return 创建出的兑换码；失败返回 null
   */
  public Cdk createNewKey(String name, String key, LocalDateTime expireat) {
    RedeemService.CreateResult result = RedeemService.create(key);
    if (!result.ok()) {
      jlogger.warn("JRedeem 无法创建兑换码 [%s]：%s", key, result.errorKey());
      return null;
    }
    Cdk cdk = result.cdk();
    if (expireat != null) {
      long expires = expireat.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
      Cdk withExpiry = new Cdk(cdk.code(), cdk.created(), expires, cdk.reward(),
          cdk.maxFulfill(), cdk.hasFulfill());
      // 构造函数不带每人限次，必须显式继承，否则会被重置成默认值
      withExpiry.maxPerPlayer(cdk.maxPerPlayer());
      CdkStore.put(withExpiry);
      if (!CdkStore.save()) {
        CdkStore.discard(cdk.code());
        return null;
      }
      return withExpiry;
    }
    return cdk;
  }
}
