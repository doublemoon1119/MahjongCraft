package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import org.joml.Quaternionf
import kotlin.math.atan

/**
 * 房間玩家預覽的腳底基線、比例與游標偏移，其他模型沿用同一版面。
 *
 * - 身體保持直立、腳底踩在基線上，只左右轉身；頭部左右轉並上下看向游標。
 * - 左右轉身與頭部轉動的幅度與原版物品欄預覽相同；原版還會把整個模型往後仰或前傾，這裡不仰。
 *
 * @property centerX 模型水平中心。
 * @property feetY 模型腳底基線。
 * @property scale 原有玩家的每單位繪製比例。
 * @property lookX 游標與模型中心的水平距離。
 * @property lookY 游標與原有視線參考點的垂直距離。
 */
internal data class RoomModelPreviewLayout(
    val centerX: Int,
    val feetY: Int,
    val scale: Int,
    val lookX: Float,
    val lookY: Float,
) {
    /** 原版預覽的座標翻轉。沒有垂直旋轉，身體保持直立。 */
    fun modelRotation(): Quaternionf = Quaternionf().rotateZ(Math.PI.toFloat())

    /** 身體的水平朝向，與原版預覽相同。 */
    fun bodyYaw(): Float = 180f + atan(lookX / LOOK_DISTANCE) * 20f

    /** 頭部的水平朝向，與原版預覽相同。 */
    fun headYaw(): Float = 180f + atan(lookX / LOOK_DISTANCE) * 40f

    /** 頭部的垂直角度：游標在上方時抬頭，在下方時低頭，幅度與原版預覽相同。 */
    fun headPitch(): Float = -atan(lookY / LOOK_DISTANCE) * 20f

    /** 房間卡片人物預覽的版面計算。 */
    companion object {
        /**
         * 按房間卡片的人物範圍計算預覽位置，不以固定正方形填滿可用空間。
         *
         * @param area 卡片上畫人物的範圍與放大倍數。
         * @param mouseX 游標水平位置。
         * @param mouseY 游標垂直位置。
         * @return 模型的展示參數。放大倍數為 1 時與未放大的卡片相同。
         */
        fun forCard(area: RoomFigureArea, mouseX: Int, mouseY: Int): RoomModelPreviewLayout = RoomModelPreviewLayout(
            centerX = area.centerX,
            feetY = area.feetY,
            scale = area.modelScale,
            lookX = area.centerX - mouseX.toFloat(),
            lookY = area.lookY - mouseY.toFloat(),
        )

        /** 原版預覽換算游標距離與轉動角度時使用的距離。 */
        private const val LOOK_DISTANCE = 40f
    }
}
