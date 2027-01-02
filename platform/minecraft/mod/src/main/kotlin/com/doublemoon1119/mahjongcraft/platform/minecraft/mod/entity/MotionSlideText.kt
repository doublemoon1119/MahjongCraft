package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlideCorner

/**
 * [MotionSlide] 與文字的轉換，用於同步到客戶端的資料。
 *
 * 格式是圓角半徑，後面依序接上每個轉折點的 `;X 偏移,Z 偏移,朝向角差`。沒有路線時是空字串。
 */
internal object MotionSlideText {
    /** 轉折點之間的分隔字元。 */
    private const val CORNER_SEPARATOR = ';'

    /** 轉折點內各數值的分隔字元。 */
    private const val VALUE_SEPARATOR = ','

    /**
     * 將路線寫成文字。
     *
     * @param slide 平移的路線。沒有時為 null。
     * @return 路線的文字。
     */
    fun write(slide: MotionSlide?): String {
        if (slide == null) return ""
        val corners = slide.corners.map { "${it.offsetX}$VALUE_SEPARATOR${it.offsetZ}$VALUE_SEPARATOR${it.yawOffsetDegrees}" }
        return (listOf(slide.cornerRadius.toString()) + corners).joinToString(CORNER_SEPARATOR.toString())
    }

    /**
     * 從文字還原路線。
     *
     * @param text [write] 寫出的文字。
     * @return 平移的路線。沒有路線時為 null。
     */
    fun read(text: String): MotionSlide? {
        if (text.isEmpty()) return null
        val parts = text.split(CORNER_SEPARATOR)
        return MotionSlide(
            corners = parts.drop(1).map { corner ->
                val (offsetX, offsetZ, yawOffset) = corner.split(VALUE_SEPARATOR)
                MotionSlideCorner(offsetX.toDouble(), offsetZ.toDouble(), yawOffset.toFloat())
            },
            cornerRadius = parts.first().toDouble(),
        )
    }
}
