package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeHandTilt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import net.minecraft.network.chat.Component
import kotlin.math.abs

/** 滑鼠模式各項設定值的文字，供設定畫面與差異清單共用。 */
internal object MouseModeConfigTexts {
    /**
     * 放大倍率。
     *
     * @param percent 百分比。
     * @return 例如「100%」。
     */
    fun zoom(percent: Int): Component = Component.literal("$percent%")

    /**
     * 角度。
     *
     * @param degrees 角度。
     * @return 例如「45°」。
     */
    fun degrees(degrees: Int): Component = Component.literal("$degrees°")

    /**
     * 鏡頭往左右偏多少。
     *
     * @param degrees 往右偏的角度，負數為往左。
     * @return 正中，或往哪一邊偏幾度。
     */
    fun side(degrees: Int): Component = when {
        degrees == 0 -> Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_SIDE_CENTER)
        degrees < 0 -> Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_SIDE_LEFT, abs(degrees))
        else -> Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_SIDE_RIGHT, degrees)
    }

    /**
     * 手牌的傾斜。
     *
     * @param tilt 傾斜多少。
     * @return 直立，或傾斜的角度。
     */
    fun handTilt(tilt: MouseModeHandTilt): Component = if (tilt == MouseModeHandTilt.UPRIGHT) {
        Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_TILT_UPRIGHT)
    } else {
        degrees(tilt.degrees)
    }

    /**
     * 打牌方式。
     *
     * @param style 打牌方式。
     * @return 名稱。
     */
    fun discardStyle(style: MouseModeDiscardStyle): Component = Component.translatable(
        when (style) {
            MouseModeDiscardStyle.SINGLE_CLICK -> MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE_SINGLE
            MouseModeDiscardStyle.DOUBLE_CLICK -> MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE_DOUBLE
        },
    )

    /**
     * 快速操作的方式。
     *
     * @param input 觸發的方式。
     * @return 名稱。
     */
    fun quickInput(input: MouseModeQuickInput): Component = Component.translatable(
        when (input) {
            MouseModeQuickInput.OFF -> MinecraftClientConfigScreenKeys.DISABLED
            MouseModeQuickInput.RIGHT_CLICK -> MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_RIGHT_CLICK
            MouseModeQuickInput.DOUBLE_CLICK_BLANK -> MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_DOUBLE_CLICK
        },
    )
}
