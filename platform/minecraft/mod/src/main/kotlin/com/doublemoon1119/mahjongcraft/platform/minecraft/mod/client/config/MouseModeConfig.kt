package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 滑鼠模式的個人設定。
 *
 * @property autoEnterEnabled 對局開始時是否自動進入。
 * @property zoomPercent 放大倍率的百分比，越大越靠近牌桌。滾輪調整後也存在這裡。
 * @property pitchDegrees 鏡頭往下看的角度。
 * @property handTilt 自己的手牌往後傾斜多少。
 * @property discardStyle 點手牌時怎麼打出。
 * @property quickPass 跳過吃、碰、槓的快速操作。
 * @property quickDiscardDrawn 打出剛摸到的牌的快速操作。
 * @property wallEnabled 發完牌之後是否繼續顯示牌牆。
 * @property laidHandsEnabled 旁觀時是否把其他人的手牌攤開平放。
 * @property waitsEnabled 旁觀時是否在各家的資訊中列出聽的牌。
 * @property dealInTilesEnabled 旁觀時是否把會放銃的手牌染紅。
 * @property tileProjectionEnabled 是否把別家手上透明牌的牌面投影到桌面上。旁觀時包含每一家。
 * @property handAnalysisEnabled 是否顯示手牌分析，與第一人稱的設定分開。
 * @property keyHintEnabled 對局開始時是否提示開啟滑鼠模式的按鍵。用過一次滑鼠模式後關閉，不列在設定畫面。
 * @throws IllegalArgumentException 倍率或角度超出可以使用的範圍時。
 */
@Serializable
data class MouseModeConfig(
    @SerialName("auto-enter-enabled") val autoEnterEnabled: Boolean = false,
    @SerialName("zoom-percent") val zoomPercent: Int = 100,
    @SerialName("pitch-degrees") val pitchDegrees: Int = 45,
    @SerialName("hand-tilt") val handTilt: MouseModeHandTilt = MouseModeHandTilt.TILTED_45,
    @SerialName("discard-style") val discardStyle: MouseModeDiscardStyle = MouseModeDiscardStyle.SINGLE_CLICK,
    @SerialName("quick-pass") val quickPass: MouseModeQuickInput = MouseModeQuickInput.OFF,
    @SerialName("quick-discard-drawn") val quickDiscardDrawn: MouseModeQuickInput = MouseModeQuickInput.OFF,
    @SerialName("wall-enabled") val wallEnabled: Boolean = true,
    @SerialName("laid-hands-enabled") val laidHandsEnabled: Boolean = false,
    @SerialName("waits-enabled") val waitsEnabled: Boolean = true,
    @SerialName("deal-in-tiles-enabled") val dealInTilesEnabled: Boolean = true,
    @SerialName("tile-projection-enabled") val tileProjectionEnabled: Boolean = true,
    @SerialName("hand-analysis-enabled") val handAnalysisEnabled: Boolean = true,
    @SerialName("key-hint-enabled") val keyHintEnabled: Boolean = true,
) {
    init {
        require(zoomPercent in ZOOM_PERCENT_RANGE) { "zoom-percent must be within $ZOOM_PERCENT_RANGE" }
        require(pitchDegrees in PITCH_DEGREES_RANGE) { "pitch-degrees must be within $PITCH_DEGREES_RANGE" }
    }

    /** 可以使用的範圍。 */
    companion object {
        /** 放大倍率百分比的範圍。 */
        val ZOOM_PERCENT_RANGE: IntRange = 60..130

        /** 往下看的角度範圍。 */
        val PITCH_DEGREES_RANGE: IntRange = 40..65
    }
}
