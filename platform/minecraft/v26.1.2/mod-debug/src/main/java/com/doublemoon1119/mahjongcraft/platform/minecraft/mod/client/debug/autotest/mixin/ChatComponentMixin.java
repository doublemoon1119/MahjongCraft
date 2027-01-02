package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 自動測試期間記錄加進聊天欄的系統訊息；訊息照常顯示。
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    /** 記錄不帶簽章的訊息：本機送給自己的與伺服器送來的系統訊息。 */
    @Inject(
        method = {
            "addClientSystemMessage(Lnet/minecraft/network/chat/Component;)V",
            "addServerSystemMessage(Lnet/minecraft/network/chat/Component;)V"
        },
        at = @At("HEAD"),
        require = 2,
        allow = 2
    )
    private void mahjongcraft$recordMessage(Component message, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) AutotestRuntime.recordChat(message);
    }
}
