package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.DiceRollPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.framePartialTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.mojang.blaze3d.platform.Lighting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.LightTexture
import net.minecraft.world.phys.AABB
import kotlin.math.roundToInt

/**
 * 滑鼠模式中擲骰的結果，代替飄在牌桌上方的面板。
 *
 * 不論鏡頭的遠近與角度，在畫面上都一樣大，顯示在骰子上方，不會蓋住骰子也不會超出畫面。
 *
 * @property configStore 擲骰結果的顯示設定。
 */
class MouseModeDicePopupRenderer(private val configStore: MahjongClientConfigStore) {
    /**
     * 畫出這一幀的結果。
     *
     * @param context 本次 GUI 繪製環境。
     */
    fun render(context: GuiCanvas) {
        val client = Minecraft.getInstance()
        val level = client.level ?: return
        if (!MouseModeHook.isAway() || !configStore.current.presentationVisibility.diceResultEnabled) return
        level.entitiesForRendering().filterIsInstance<DiceRollPresentationEntity>().forEach { roll ->
            val tableId = roll.managedTableId ?: return@forEach
            val view = MouseModeHook.cameraView(tableId) ?: return@forEach
            val frame = DiceRollPanel.frameOf(roll, client.framePartialTick) ?: return@forEach
            val opacity = frame.opacity * view.progress.toFloat()
            if (opacity < MINIMUM_OPACITY) return@forEach
            val dice = level.entitiesForRendering()
                .filter { it is MahjongDiceEntity && it.managedTableId == tableId }
                .map { it.boundingBox }
            val area = areaOf(context, view, dice.ifEmpty { listOf(roll.boundingBox) }, DiceRollPanel.width(roll.points.size).roundToInt())
            draw(context, area, roll.points, frame.copy(opacity = opacity))
        }
    }

    /**
     * 提示的範圍：骰子的正上方，太靠近邊緣時往畫面內移。
     *
     * @param context 本次 GUI 繪製環境。
     * @param view 目前的鏡頭。
     * @param dice 桌上每顆骰子的世界範圍。
     * @param width 提示的寬度。
     * @return 畫面上的範圍。
     */
    private fun areaOf(context: GuiCanvas, view: MouseModeCameraView, dice: List<AABB>, width: Int): ScreenRectangle {
        val points = dice.flatMap { box ->
            listOf(box.minX, box.maxX).flatMap { x ->
                listOf(box.minZ, box.maxZ).mapNotNull { z -> view.shot.screenPosition(x, box.maxY, z, view.aspect) }
            }
        }
        val height = DiceRollPanel.PANEL_HEIGHT.roundToInt()
        val center = if (points.isEmpty()) 0.0 else (points.minOf { it.first } + points.maxOf { it.first }) / 2
        val highest = points.maxOfOrNull { it.second } ?: 0.0
        val left = ((center + 1) / 2 * context.guiWidth() - width / 2.0).roundToInt()
        val top = ((1 - highest) / 2 * context.guiHeight() - DISTANCE - height).roundToInt()
        return ScreenRectangle(
            left.coerceIn(MARGIN, (context.guiWidth() - MARGIN - width).coerceAtLeast(MARGIN)),
            top.coerceIn(MARGIN, (context.guiHeight() - MARGIN - height).coerceAtLeast(MARGIN)),
            width,
            height,
        )
    }

    /** 畫法，主題預覽也使用。 */
    companion object {
        /** 低於這個不透明度時不畫。 */
        private const val MINIMUM_OPACITY: Float = 0.05f

        /** 提示與畫面邊緣的距離。 */
        private const val MARGIN: Int = 4

        /** 提示與骰子的距離。 */
        private const val DISTANCE: Int = 8

        /** 骰子往前移的距離，整顆都在背景前面。 */
        private const val DICE_Z: Float = 50f

        /**
         * 在指定的範圍畫出擲骰結果。
         *
         * @param context 本次 GUI 繪製環境。
         * @param area 畫面上的範圍，大小為 [DiceRollPanel] 的大小。
         * @param points 依骰子順序排列的點數。
         * @param frame 動畫狀態。
         */
        internal fun draw(context: GuiCanvas, area: ScreenRectangle, points: List<Int>, frame: DiceRollPanel.Frame) {
            val client = Minecraft.getInstance()
            val centerX = area.left() + area.width() / 2f
            val centerY = area.top() + area.height() / 2f
            context.tinted(frame.opacity) {
                context.fillBackground(
                    background = InterfaceBackground.WORLD_DICE,
                    left = area.left(),
                    top = area.top(),
                    right = area.right(),
                    bottom = area.bottom(),
                    color = WorldPanelRenderer.withAlpha(DiceRollPanel.PANEL_RGB, DiceRollPanel.PANEL_BASE_ALPHA),
                )
                val text = DiceRollPanel.totalText(points)
                context.drawString(
                    font = client.font,
                    text = text,
                    x = (centerX - client.font.width(text) / 2f).roundToInt(),
                    y = (centerY + DiceRollPanel.TOTAL_TEXT_Y).roundToInt(),
                    color = DiceRollPanel.TOTAL_TEXT_RGB,
                )
            }
            val matrices = context.graphics.pose()
            matrices.pushPose()
            matrices.translate(centerX, centerY, DICE_Z)
            // 畫面的 Z 往觀看者，與面板座標相反。
            matrices.scale(1f, 1f, -1f)
            // 骰子正對畫面，光也從正面照，點數那一面才不會偏暗。
            Lighting.setupForFlatItems()
            DiceRollPanel.renderDice(points, frame.diceScale, matrices, WorldCanvas(context.graphics.bufferSource()), LightTexture.FULL_BRIGHT)
            matrices.popPose()
            context.graphics.flush()
            Lighting.setupFor3DItems()
        }
    }
}
