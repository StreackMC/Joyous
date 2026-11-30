package com.github.streackmc.Joyous.Entroprix;

import java.util.UUID;
import java.util.function.Consumer;

import org.bukkit.entity.Player;

import com.github.streackmc.Joyous.utils.interact.IPageContext;
import com.github.streackmc.Joyous.utils.interact.input.AbstractChatPage;
import com.github.streackmc.Joyous.utils.interact.input.ChatPrompt;

/**
 * 编辑器里的一次文本输入
 * <p>
 * 只是把「问什么 / 拿到什么」接起来，提示语一律由 {@code ChatInput} 统一发送，
 * 这里不碰任何玩家可见文本。
 *
 * @author Neonai
 * @since 0.4.1
 */
final class EntroprixFieldChatPage extends AbstractChatPage {

  static final String KEY = "entroprix.editor.input";

  private final String purpose = UUID.randomUUID().toString();
  private final ChatPrompt prompt;
  private final Consumer<String> consumer;

  EntroprixFieldChatPage(ChatPrompt prompt, Consumer<String> consumer) {
    this.prompt = prompt;
    this.consumer = consumer;
  }

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String purpose() {
    return purpose;
  }

  @Override
  public ChatPrompt prompt(Player viewer) {
    return prompt;
  }

  @Override
  public String initialValue(Player viewer) {
    return prompt.oldValue() == null ? "" : prompt.oldValue();
  }

  @Override
  public void onInput(IPageContext ctx, String text) {
    consumer.accept(text);
    ctx.close();
  }
}
