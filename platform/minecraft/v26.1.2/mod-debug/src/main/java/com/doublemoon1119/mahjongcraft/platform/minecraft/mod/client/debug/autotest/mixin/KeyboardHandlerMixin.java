package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.PreeditEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 自動測試期間忽略鍵盤按鍵與文字輸入。 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    /** 忽略按鍵。 */
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$ignoreKey(long window, int action, KeyEvent event, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) callbackInfo.cancel();
    }

    /** 忽略文字輸入。 */
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$ignoreCharacter(long window, CharacterEvent event, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) callbackInfo.cancel();
    }

    /** 忽略輸入法組字中的文字。 */
    @Inject(method = "preeditCallback", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$ignorePreedit(long window, PreeditEvent event, CallbackInfo callbackInfo) {
        if (AutotestRuntime.isActive()) callbackInfo.cancel();
    }
}
