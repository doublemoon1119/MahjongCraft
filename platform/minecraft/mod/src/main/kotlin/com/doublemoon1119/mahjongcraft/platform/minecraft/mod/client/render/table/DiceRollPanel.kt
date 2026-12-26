package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.ItemRenderer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import kotlin.math.PI
import kotlin.math.sin

/**
 * 擲骰結果面板的大小、動畫與內容，供牌桌上方的面板與滑鼠模式畫面上的提示共用。
 *
 * 座標的原點在面板正中央，X 往右、Y 往下、Z 往遠處，一個單位是一個畫面像素。
 */
internal object DiceRollPanel {
    /** 面板固定高度。 */
    const val PANEL_HEIGHT = 64f

    /** 合計文字的垂直位置。 */
    const val TOTAL_TEXT_Y = 15f

    /** 面板不透明部分的 RGB。 */
    const val PANEL_RGB = 0x1A2232

    /** 與 Round Info／Player Info `0xB0` 背景 alpha 一致的比例。 */
    const val PANEL_BASE_ALPHA = 176f / 255f

    /** 合計文字不透明部分的 RGB。 */
    const val TOTAL_TEXT_RGB = 0xFFD966

    /** 支援的骰子數量。 */
    private val SUPPORTED_DICE_COUNTS = 2..3

    /** 單顆結果骰子的畫面尺寸，約為桌面骰子的四倍。 */
    private const val DICE_PIXEL_SIZE = 22f

    /** 相鄰骰子中心距離。 */
    private const val DICE_CENTER_GAP = 31f

    /** 背景左右 padding。 */
    private const val HORIZONTAL_PADDING = 14f

    /** 骰子中心的垂直位置。 */
    private const val DICE_CENTER_Y = -8f

    /** 骰子相對背景向觀看者移動的距離。 */
    private const val DICE_Z = -0.04f

    /** 把原本朝上的結果面轉到 billboard 正面的額外旋轉。 */
    private const val RESULT_FACE_ROTATION_DEGREES = -90f

    /** 將骰子模型的實際幾何中心對齊 item renderer 旋轉原點。 */
    private const val DICE_MODEL_CENTER_OFFSET_Y = 3.0 / 16.0

    /** 入場回彈時長。 */
    private const val ENTRANCE_TICKS = 8.0

    /** 入場起始縮放。 */
    private const val ENTRANCE_START_SCALE = 0.82

    /** 入場回彈額外振幅。 */
    private const val ENTRANCE_OVERSHOOT = 0.07

    /** 共用骰子物品模型。 */
    private val DICE_STACK = ItemStack(ModItems.MAHJONG_DICE)

    /**
     * 一刻的動畫狀態。
     *
     * @property opacity 背景與文字的不透明度。
     * @property diceScale 骰子的縮放。
     */
    data class Frame(val opacity: Float, val diceScale: Float)

    /**
     * 面板這一刻的樣子。
     *
     * @param entity 擲骰結果。
     * @param tickDelta 本 tick 的部分經過時間。
     * @return 動畫狀態。伺服器尚未確認、結果尚未揭示或已結束時為 null。
     */
    fun frameOf(entity: DiceRollPresentationEntity, tickDelta: Float): Frame? {
        val elapsed = entity.elapsedResultTicks(tickDelta)
        val duration = (entity.endGameTime - entity.revealGameTime).toDouble()
        if (!entity.displayConfirmed || elapsed < 0.0 || elapsed >= duration || entity.points.size !in SUPPORTED_DICE_COUNTS) return null
        val opacity = panelAlpha(elapsed, duration)
        val exitScale = if (elapsed > duration - DiceRollPresentationEntity.FADE_OUT_TICKS) opacity else 1f
        return Frame(opacity = opacity, diceScale = entranceScale(elapsed) * exitScale)
    }

    /**
     * 合計的文字。
     *
     * @param points 依骰子順序排列的點數。
     * @return 文字。
     */
    fun totalText(points: List<Int>): Component = Component.translatable(MinecraftMessageKeys.DICE_ROLL_TOTAL, points.sum())

    /**
     * 依點數數量等距排列結果骰子。
     *
     * @param itemRenderer 原版的物品繪製器，讓結果與桌面骰子使用相同的模型及材質。
     * @param points 依骰子順序排列的點數。
     * @param scale 結果動畫目前的縮放。
     * @param matrices 目前繪製矩陣。
     * @param consumers 頂點消費者。
     * @param light 世界光照值。
     */
    fun renderDice(
        itemRenderer: ItemRenderer,
        points: List<Int>,
        scale: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        val groupWidth = (points.size - 1) * DICE_CENTER_GAP
        points.forEachIndexed { index, pointValue ->
            val centerX = -groupWidth / 2f + index * DICE_CENTER_GAP
            renderDie(itemRenderer, MahjongDicePoint.fromValueOrDefault(pointValue), centerX, DICE_CENTER_Y, scale, matrices, consumers, light)
        }
    }

    /**
     * 重用骰子 item model，將指定點數由朝上姿態轉成朝向目前觀看者。
     *
     * @param itemRenderer 原版的物品繪製器。
     * @param point 骰子朝上的點數與姿態。
     * @param centerX 骰子中心的水平位置。
     * @param centerY 骰子中心的垂直位置。
     * @param scale 結果動畫目前的縮放。
     * @param matrices 目前繪製矩陣。
     * @param consumers 頂點消費者。
     * @param light 世界光照值。
     */
    private fun renderDie(
        itemRenderer: ItemRenderer,
        point: MahjongDicePoint,
        centerX: Float,
        centerY: Float,
        scale: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        matrices.pushPose()
        matrices.translate(centerX.toDouble(), centerY.toDouble(), DICE_Z.toDouble())
        matrices.scale(DICE_PIXEL_SIZE * scale, DICE_PIXEL_SIZE * scale, DICE_PIXEL_SIZE * scale)
        matrices.mulPose(Axis.XP.rotationDegrees(RESULT_FACE_ROTATION_DEGREES))
        matrices.mulPose(Axis.XP.rotationDegrees(point.xRotationDegrees))
        matrices.mulPose(Axis.YP.rotationDegrees(point.yRotationDegrees))
        matrices.translate(0.0, DICE_MODEL_CENTER_OFFSET_Y, 0.0)
        itemRenderer.renderStatic(
            DICE_STACK,
            ItemDisplayContext.HEAD,
            light,
            OverlayTexture.NO_OVERLAY,
            matrices,
            consumers,
            null,
            point.value,
        )
        matrices.popPose()
    }

    /**
     * 依淡入、閱讀與淡出階段取得面板透明度。
     *
     * @param elapsed 結果揭示後經過的遊戲 tick。
     * @param duration 結果面板總顯示 tick 數。
     * @return 目前面板透明度。
     */
    private fun panelAlpha(elapsed: Double, duration: Double): Float = WorldPanelRenderer.phaseAlpha(
        value = elapsed,
        inStart = 0.0,
        inEnd = DiceRollPresentationEntity.FADE_IN_TICKS,
        outStart = duration - DiceRollPresentationEntity.FADE_OUT_TICKS,
        outEnd = duration,
    )

    /**
     * 淡入時加入輕微放大回彈，提升結果落定感。
     *
     * @param elapsed 結果揭示後經過的遊戲 tick。
     * @return 入場動畫的縮放比例。
     */
    private fun entranceScale(elapsed: Double): Float {
        val progress = (elapsed / ENTRANCE_TICKS).coerceIn(0.0, 1.0)
        return (ENTRANCE_START_SCALE + (1.0 - ENTRANCE_START_SCALE) * progress + sin(progress * PI) * ENTRANCE_OVERSHOOT).toFloat()
    }

    /**
     * 依骰子數量計算對稱背景寬度。
     *
     * @param diceCount 結果骰子數量。
     * @return 含左右留白的面板寬度。
     */
    fun width(diceCount: Int): Float = HORIZONTAL_PADDING * 2f + DICE_PIXEL_SIZE + (diceCount - 1) * DICE_CENTER_GAP
}
