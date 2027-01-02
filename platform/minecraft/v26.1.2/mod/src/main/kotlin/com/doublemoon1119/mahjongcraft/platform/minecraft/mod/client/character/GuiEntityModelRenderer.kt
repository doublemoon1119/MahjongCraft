package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.SceneLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.drawFlatScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.entityLikeInventory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.previewStateOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.worldMatrices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.framePartialTick
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.player.Player
import org.joml.Quaternionf
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 房間模型沿用玩家的預覽版面，以原版物品欄的步驟畫出實體。
 *
 * - 身體直立、腳底踩在基線上，頭部看向游標，見 [RoomModelPreviewLayout]。
 * - 一律以站姿畫出，頭上不畫名字，見 [PreviewStandingPose]。
 */
internal object GuiEntityModelRenderer {
    /**
     * 依卡片原有基線與游標偏移繪製。暫時改寫的朝向在成功或失敗時都還原。
     *
     * @param entity 已載入的本人或獨立預覽模型。
     * @param context GUI 繪製上下文。
     * @param area 卡片上畫人物的範圍與放大倍數。
     * @param mouseX 游標水平位置。
     * @param mouseY 游標垂直位置。
     * @return 尺寸有效並完成繪製時為 true。
     */
    fun render(entity: Entity, context: GuiCanvas, area: RoomFigureArea, mouseX: Int, mouseY: Int): Boolean {
        if (area.width <= 0 || !entity.bbHeight.isFinite() || !entity.bbWidth.isFinite() || entity.bbHeight <= 0f || entity.bbWidth <= 0f || entity.bbHeight > 128f || entity.bbWidth > 128f) return false
        val view = RoomModelPreviewLayout.forCard(area, mouseX, mouseY)
        val scale = if (entity is Player) view.scale else (view.scale * minOf(1f, RoomFigureArea.MODEL_EXTENT / maxOf(entity.bbHeight, entity.bbWidth))).toInt().coerceAtLeast(1)
        PreviewStandingPose.render(entity) {
            PreviewAngles(entity).use {
                if (entity is LivingEntity) {
                    entity.yBodyRot = view.bodyYaw()
                    entity.yBodyRotO = view.bodyYaw()
                    entity.setYRot(view.headYaw())
                    entity.setXRot(view.headPitch())
                    entity.xRotO = view.headPitch()
                    entity.yHeadRot = view.headYaw()
                    entity.yHeadRotO = view.headYaw()
                } else {
                    entity.setYRot(view.bodyYaw())
                }
                entity.yRotO = entity.yRot
                val living = entity as? LivingEntity
                val state = previewStateOf(entity, if (living != null) 1f else Minecraft.getInstance().framePartialTick)
                val matrices = context.worldMatrices()
                context.drawFlatScene(area = sceneArea(context, entity, view.centerX, view.feetY, scale), light = SceneLight.INVENTORY) { canvas ->
                    canvas.entityLikeInventory(
                        state = state,
                        x = view.centerX.toFloat(),
                        y = view.feetY.toFloat(),
                        scale = if (living == null) scale.toFloat() else scale / living.scale,
                        rotation = if (living == null) view.modelRotation() else Quaternionf().rotateZ(Math.PI.toFloat()),
                        matrices = matrices,
                    )
                }
            }
        }
        return true
    }

    /**
     * 畫面上要保留給實體的範圍。
     *
     * - 生物依站立時的高度計算，比生物大一圈，不會切掉轉動中的頭與手。
     * - 其他實體的模型可以遠比碰撞箱大，使用整個畫面。
     *
     * @param context GUI 繪製上下文。
     * @param entity 要畫的實體。
     * @param centerX 實體中心的水平位置。
     * @param feetY 實體腳底的垂直位置。
     * @param scale 縮放倍率。
     * @return 範圍，以目前平移與縮放套用之後的畫面座標計。
     */
    private fun sceneArea(context: GuiCanvas, entity: Entity, centerX: Int, feetY: Int, scale: Int): ScreenRectangle {
        val screen = ScreenRectangle(0, 0, context.guiWidth(), context.guiHeight())
        if (entity !is LivingEntity) return screen
        val height = entity.getDimensions(Pose.STANDING).height() * scale
        val halfExtent = ceil(height).toInt()
        val boxCenterY = (feetY - height / 2).roundToInt()
        val box = ScreenRectangle(centerX - halfExtent, boxCenterY - halfExtent, halfExtent * 2, halfExtent * 2).transformMaxBounds(context.graphics.pose())
        return box.intersection(screen) ?: ScreenRectangle.empty()
    }

    /**
     * 預覽時暫改實體的朝向。繪製拋錯時也恢復本人。
     *
     * @property entity 此次預覽的實體。
     */
    private class PreviewAngles(private val entity: Entity) : AutoCloseable {
        /** 進入前的水平朝向。 */
        private val yaw = entity.yRot

        /** 進入前上一刻的水平朝向。 */
        private val previousYaw = entity.yRotO

        /** 進入前的垂直朝向。 */
        private val pitch = entity.xRot

        /** 進入前上一刻的垂直朝向。 */
        private val previousPitch = entity.xRotO

        /** 進入前生物的身體與頭部朝向，依序為身體、上一刻的身體、頭部、上一刻的頭部。不是生物時為 null。 */
        private val living = (entity as? LivingEntity)?.let { listOf(it.yBodyRot, it.yBodyRotO, it.yHeadRot, it.yHeadRotO) }

        /** 即使預覽失敗，也還原暫時修改的角度。 */
        override fun close() {
            entity.setYRot(yaw)
            entity.yRotO = previousYaw
            entity.setXRot(pitch)
            entity.xRotO = previousPitch
            val (body, previousBody, head, previousHead) = living ?: return
            entity as LivingEntity
            entity.yBodyRot = body
            entity.yBodyRotO = previousBody
            entity.yHeadRot = head
            entity.yHeadRotO = previousHead
        }
    }
}
