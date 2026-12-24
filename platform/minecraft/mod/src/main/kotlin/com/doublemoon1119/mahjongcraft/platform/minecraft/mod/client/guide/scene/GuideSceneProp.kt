package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerPosture
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination

/** 場景中的一件麻將用品，畫法與放在桌上的相同。 */
internal sealed interface GuideSceneProp {
    /** 底面中心的 X 座標。 */
    val x: Double

    /** 底面的 Y 座標。 */
    val y: Double

    /** 底面中心的 Z 座標。 */
    val z: Double

    /** Minecraft 慣例的水平朝向。 */
    val yaw: Float

    /** 相對標準大小的縮放倍率，以底面中心為基準。 */
    val scale: Double

    /** 縮放前，任何朝向都包得住的水平半徑。 */
    val radius: Double

    /** 縮放前的高度。 */
    val height: Double

    /**
     * 骰子。
     *
     * @property point 朝上的點數。
     */
    data class Dice(
        val point: MahjongDicePoint,
        override val x: Double,
        override val y: Double,
        override val z: Double,
        override val yaw: Float,
        override val scale: Double = 1.0,
    ) : GuideSceneProp {
        override val radius: Double get() = height
        override val height: Double get() = MahjongDiceEntity.SIZE.toDouble()
    }

    /**
     * 點棒。
     *
     * @property denomination 面額。
     */
    data class ScoringStick(
        val denomination: MahjongScoringStickDenomination,
        override val x: Double,
        override val y: Double,
        override val z: Double,
        override val yaw: Float,
        override val scale: Double = 1.0,
    ) : GuideSceneProp {
        override val radius: Double get() = MahjongScoringStickEntity.STICK_WIDTH / 2.0
        override val height: Double get() = MahjongScoringStickEntity.STICK_HEIGHT.toDouble()
    }

    /**
     * 牌尺。
     *
     * @property color 顏色。
     * @property posture 擺法。
     */
    data class Ruler(
        val color: MahjongRulerColor,
        val posture: MahjongRulerPosture,
        override val x: Double,
        override val y: Double,
        override val z: Double,
        override val yaw: Float,
        override val scale: Double = 1.0,
    ) : GuideSceneProp {
        override val radius: Double get() = MahjongRulerDimensions.LENGTH / 2.0
        override val height: Double get() = MahjongRulerDimensions.height(posture)
    }
}
