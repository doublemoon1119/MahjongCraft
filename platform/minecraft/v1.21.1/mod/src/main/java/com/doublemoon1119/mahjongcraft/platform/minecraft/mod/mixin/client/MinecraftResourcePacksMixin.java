package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ResourcePacksClearedHook;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 資源載入失敗時，讓主題切換立即存回玩家的資源包清單。 */
@Mixin(Minecraft.class)
public abstract class MinecraftResourcePacksMixin {
    /** 原版關閉玩家的資源包、存檔並開始再載入一次之後，通知監聽器。 */
    @Inject(method = "clearResourcePacksOnError", at = @At("TAIL"))
    private void mahjongcraft$afterResourcePacksCleared(CallbackInfo callbackInfo) {
        ResourcePacksClearedHook.fire();
    }
}
