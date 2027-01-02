package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin.accessor;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 讓自動測試執行聊天訊息的點擊動作，與在聊天畫面上點擊相同。 */
@Mixin(ChatScreen.class)
public interface ChatScreenAccessor {
    /**
     * 呼叫原版的點擊處理。
     *
     * @param clicked 被點擊的文字樣式。
     * @param allowInsertions 是否允許把文字插入輸入欄。
     * @return 有動作可以執行時為 true。
     */
    @Invoker("handleComponentClicked")
    boolean mahjongcraft$clickMessage(Style clicked, boolean allowInsertions);
}
