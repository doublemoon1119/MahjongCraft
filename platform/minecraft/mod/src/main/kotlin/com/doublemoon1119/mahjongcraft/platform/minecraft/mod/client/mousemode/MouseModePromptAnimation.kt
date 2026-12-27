package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 輪到本人決定時，操作按鈕與倒數的入場動畫。只影響畫面，按鈕可以點的範圍一開始就在定位。 */
internal object MouseModePromptAnimation {
    /** 按鈕從右邊多遠的地方滑進來。 */
    const val SLIDE_DISTANCE: Float = 24f

    /** 一顆按鈕滑到定位要多久。 */
    private val BUTTON_DURATION: Duration = 150.milliseconds

    /** 左邊一顆按鈕比右邊一顆晚多久開始。 */
    private val BUTTON_STAGGER: Duration = 30.milliseconds

    /** 倒數放大再縮回要多久。 */
    private val COUNTDOWN_DURATION: Duration = 250.milliseconds

    /** 倒數最多放大多少。 */
    private const val COUNTDOWN_GROWTH: Float = 0.12f

    /**
     * 一顆按鈕的入場進度，先快後慢。
     *
     * @param elapsed 按鈕出現後過了多久。
     * @param order 從右邊數來第幾顆，從 0 起算。
     * @return 0 為還沒出現，1 為已經停在定位。
     */
    fun buttonProgress(elapsed: Duration, order: Int): Float {
        val remaining = 1 - ((elapsed - BUTTON_STAGGER * order) / BUTTON_DURATION).coerceIn(0.0, 1.0)
        return (1 - remaining * remaining).toFloat()
    }

    /**
     * 倒數的大小。
     *
     * @param elapsed 輪到本人決定後過了多久。
     * @return 平常大小的幾倍。
     */
    fun countdownScale(elapsed: Duration): Float = 1 + COUNTDOWN_GROWTH * sin((elapsed / COUNTDOWN_DURATION).coerceIn(0.0, 1.0) * PI).toFloat()
}
