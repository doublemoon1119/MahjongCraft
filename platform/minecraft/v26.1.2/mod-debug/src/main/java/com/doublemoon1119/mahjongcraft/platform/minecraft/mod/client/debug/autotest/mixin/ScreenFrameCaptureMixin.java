package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestFrameCapture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 畫面實際畫了：在方法本身記錄，載入器在事件取消時不呼叫它，見 {@link AutotestFrameCapture}。 */
@Mixin(Screen.class)
public abstract class ScreenFrameCaptureMixin {
    /** 畫這個畫面。 */
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", at = @At("HEAD"), require = 1, allow = 1)
    private void mahjongcraft$onDraw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        AutotestFrameCapture.onScreenDraw(this);
    }
}
