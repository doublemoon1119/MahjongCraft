package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin.accessor;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 讓自動測試以原版的滑鼠按鍵處理送出一次點擊，見 {@code AutotestMouse}。 */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    /**
     * 設定原版記錄的游標水平位置。
     *
     * @param x 以視窗像素計的位置。
     */
    @Accessor("xpos")
    void mahjongcraft$setXpos(double x);

    /**
     * 設定原版記錄的游標垂直位置。
     *
     * @param y 以視窗像素計的位置。
     */
    @Accessor("ypos")
    void mahjongcraft$setYpos(double y);

    /**
     * 呼叫原版的滑鼠按鍵處理。
     *
     * @param window 視窗代號。
     * @param button 滑鼠按鍵與同時按著的修飾鍵。
     * @param action 按下或放開。
     */
    @Invoker("onButton")
    void mahjongcraft$onPress(long window, MouseButtonInfo button, int action);
}
