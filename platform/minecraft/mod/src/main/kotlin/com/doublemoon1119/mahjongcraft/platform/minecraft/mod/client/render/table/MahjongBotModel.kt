package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.ColorScalingVertexConsumer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.scaleKeepingNormals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotArmAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemDisplayContext
import kotlin.math.PI
import kotlin.math.sin

/** 以標準牌體模型搭配方塊短手腳畫出麻將機器人，不需要實體，也不需要在世界中。 */
object MahjongBotModel {
    /** 四肢模型繼承牌體圖集，六面都使用白色區域。 */
    val LIMB_MODEL_ID: Identifier = resourceId(BuiltInAiCharacters.TILE_MASCOT_LIMB_MODEL_ID)

    /** 牌體世界高度。 */
    private const val BODY_HEIGHT: Float = 0.8f

    /** 標準牌體 HEAD 變換後的高度為 0.15 格。 */
    private const val BODY_SCALE: Float = BODY_HEIGHT / 0.15f

    /** 肩膀在牌體上方三分之一附近，不與牌頂齊平。 */
    private const val SHOULDER_HEIGHT: Float = BODY_HEIGHT * 0.65f

    /** 坐姿左右各向外偏開的角度。 */
    private const val SEATED_LEG_SPREAD: Float = 12f

    /** 小幅待機擺動角度。 */
    private const val IDLE_SWING_ANGLE: Float = 2.5f

    /** 手臂方柱寬度。 */
    private const val ARM_WIDTH: Float = 0.20f

    /** 手臂長度。 */
    private const val ARM_LENGTH: Float = 0.40f

    /** 肩膀與牌體中心的水平距離。 */
    private const val ARM_OFFSET: Float = 0.40f

    /** 腿部方柱寬度。 */
    private const val LEG_WIDTH: Float = 0.28f

    /** 加深的短腿厚度。 */
    private const val LEG_DEPTH: Float = 0.32f

    /** 腿長。 */
    private const val LEG_LENGTH: Float = 0.38f

    /** 腿部左右距離。 */
    private const val LEG_OFFSET: Float = 0.16f

    /** 坐姿往前伸腿的角度。 */
    private const val SEATED_LEG_ANGLE: Float = 90f

    /** 一對手臂共用的小方柱模型。 */
    private val arm = LimbDimensions(
        width = ARM_WIDTH,
        length = ARM_LENGTH,
        depth = ARM_WIDTH,
    )

    /** 一對短腿共用的小方柱模型。 */
    private val leg = LimbDimensions(
        width = LEG_WIDTH,
        length = LEG_LENGTH,
        depth = LEG_DEPTH,
    )

    /**
     * 以指定姿勢畫出機器人。
     *
     * @param faceAssetKey 牌體正面的牌面資源鍵。
     * @param yaw 水平朝向。
     * @param matrices 目前模型矩陣，原點在腳底。
     * @param vertexConsumers 頂點緩衝。
     * @param light 光照。
     * @param seated 是否以坐姿繪製。
     * @param swingProgress 揮手進度，0 到 1。
     * @param idleTime 待機擺臂的相位，單位為弧度。0 表示手臂自然下垂。
     * @param alpha 0 到 1 之間的不透明度。小於 1 時以半透明圖層畫出淡化的機器人。
     */
    fun render(
        faceAssetKey: String,
        yaw: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
        seated: Boolean,
        swingProgress: Float = 0f,
        idleTime: Double = 0.0,
        alpha: Float = 1f,
    ) {
        val hipY = if (seated) MahjongStoolSeatGeometry.SEATED_BOTTOM_HEIGHT.toFloat() else LEG_LENGTH
        val swing = MahjongBotArmAnimation.swingDegrees(swingProgress)
        val idleLeft = sin(idleTime).toFloat() * IDLE_SWING_ANGLE
        val idleRight = sin(idleTime + PI).toFloat() * IDLE_SWING_ANGLE
        matrices.pushPose()
        matrices.mulPose(Axis.YP.rotationDegrees(180f - yaw))
        renderLeg(-LEG_OFFSET, hipY, seated, SEATED_LEG_SPREAD, matrices, vertexConsumers, light, alpha)
        renderLeg(LEG_OFFSET, hipY, seated, -SEATED_LEG_SPREAD, matrices, vertexConsumers, light, alpha)
        matrices.pushPose()
        matrices.translate(0f, hipY, 0f)
        renderLimb(arm, -ARM_OFFSET, SHOULDER_HEIGHT, idleLeft, matrices, vertexConsumers, light, alpha = alpha)
        renderLimb(
            dimensions = arm,
            x = ARM_OFFSET,
            y = SHOULDER_HEIGHT,
            angle = swing + idleRight,
            matrices = matrices,
            consumers = vertexConsumers,
            light = light,
            yaw = MahjongBotArmAnimation.yawDegrees(swingProgress),
            roll = MahjongBotArmAnimation.rollDegrees(swingProgress),
            alpha = alpha,
        )
        matrices.translate(0f, BODY_HEIGHT / 2f, 0f)
        matrices.scale(BODY_SCALE, BODY_SCALE, BODY_SCALE)
        MahjongTileItemRenderer.renderWithAppearance(
            appearanceId = BuiltInMinecraftTileAppearances.DEFAULT.id,
            assetKey = faceAssetKey,
            mode = ItemDisplayContext.HEAD,
            matrices = matrices,
            vertexConsumers = vertexConsumers,
            light = light,
            overlay = OverlayTexture.NO_OVERLAY,
            alpha = alpha,
        )
        matrices.popPose()
        matrices.popPose()
    }

    /**
     * 坐姿時先將腿部向外展，再往前伸。站姿維持直立。
     *
     * @param x 臀部水平位置。
     * @param y 臀部高度。
     * @param seated 是否正在乘坐。
     * @param spread 坐姿外展角度。
     * @param matrices 目前模型矩陣。
     * @param consumers 頂點緩衝。
     * @param light 世界光照。
     * @param alpha 0 到 1 之間的不透明度。
     */
    private fun renderLeg(
        x: Float,
        y: Float,
        seated: Boolean,
        spread: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
        alpha: Float,
    ) {
        matrices.pushPose()
        matrices.translate(x, y, 0f)
        if (seated) matrices.mulPose(Axis.YP.rotationDegrees(spread))
        renderLimb(leg, 0f, 0f, if (seated) SEATED_LEG_ANGLE else 0f, matrices, consumers, light, alpha = alpha)
        matrices.popPose()
    }

    /**
     * 在局部位置繪製一條手臂或腿。
     *
     * @param dimensions 方柱尺寸。
     * @param x 肩膀或臀部的水平位置。
     * @param y 肩膀或臀部的高度。
     * @param angle 相對直立方向的前擺角度。
     * @param matrices 目前模型矩陣。
     * @param consumers 頂點緩衝。
     * @param light 世界光照。
     * @param yaw 手臂的水平旋轉角度。
     * @param roll 手臂向身體內側的旋轉角度。
     * @param alpha 0 到 1 之間的不透明度。小於 1 時改用半透明圖層。
     */
    private fun renderLimb(
        dimensions: LimbDimensions,
        x: Float,
        y: Float,
        angle: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
        yaw: Float = 0f,
        roll: Float = 0f,
        alpha: Float = 1f,
    ) {
        matrices.pushPose()
        matrices.translate(x, y, 0f)
        matrices.mulPose(Axis.ZP.rotationDegrees(roll))
        matrices.mulPose(Axis.YP.rotationDegrees(yaw))
        matrices.mulPose(Axis.XP.rotationDegrees(angle))
        matrices.scaleKeepingNormals(dimensions.width, dimensions.length, dimensions.depth)
        matrices.translate(-0.5, -1.0, -0.5)
        val client = Minecraft.getInstance()
        val model = ClientModels.find(LIMB_MODEL_ID) ?: client.modelManager.missingModel
        client.blockRenderer.modelRenderer.renderModel(
            matrices.last(),
            if (alpha < 1f) {
                ColorScalingVertexConsumer(delegate = consumers.getBuffer(RenderType.itemEntityTranslucentCull(InventoryMenu.BLOCK_ATLAS)), opacity = alpha)
            } else {
                consumers.getBuffer(RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS))
            },
            null,
            model,
            1f,
            1f,
            1f,
            light,
            OverlayTexture.NO_OVERLAY,
        )
        matrices.popPose()
    }

    /**
     * 從關節向下延伸的方柱尺寸。各面材質由共用模型指定。
     *
     * @property width 世界寬度。
     * @property length 世界長度。
     * @property depth 世界厚度。
     */
    private class LimbDimensions(
        val width: Float,
        val length: Float,
        val depth: Float,
    )
}
