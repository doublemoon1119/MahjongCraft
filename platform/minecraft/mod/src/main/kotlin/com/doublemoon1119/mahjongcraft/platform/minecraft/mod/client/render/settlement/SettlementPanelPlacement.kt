package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.ScreenPanelFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.UprightPanelFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.cameraFacingRotation
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderDispatcher
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.uuid.Uuid

/**
 * 結算面板這一幀放在哪裡。
 *
 * - 平常直立在牌桌上方，水平轉向鏡頭，見 [UprightPanelFacing]。
 * - 滑鼠模式中固定在畫面正中央，見 [ScreenPanelFraming]。進入與離開時跟著鏡頭在兩者之間平順移動。
 *
 * @property origin 面板原點的世界座標。
 * @property rotation 面板的轉向。
 * @property scale 面板一個文字座標單位的世界長度。
 * @property screenShare 面板固定在畫面上的程度，0 為在牌桌上方，1 為完全固定在畫面上。
 * @property backdrop 面板後面遮住整個畫面的暗幕。在牌桌上方時為 null。
 */
internal class SettlementPanelPlacement private constructor(
    val origin: Vec3,
    val rotation: Quaternionf,
    val scale: Float,
    val screenShare: Float = 0f,
    private val backdrop: Backdrop? = null,
) {
    /**
     * 剛好蓋住整個畫面的範圍。
     *
     * @property center 畫面正中央的世界座標。
     * @property rotation 面向鏡頭的轉向。
     * @property halfWidth 世界中的半寬。
     * @property halfHeight 世界中的半高。
     */
    private class Backdrop(val center: Vec3, val rotation: Quaternionf, val halfWidth: Float, val halfHeight: Float)

    /**
     * 面板佔用的範圍，以面板的文字座標表示：y 往下，原點在面板原點。
     *
     * @property halfWidth 面板半寬。
     * @property top 面板上界。
     * @property bottom 面板下界。
     */
    data class Bounds(val halfWidth: Float, val top: Float, val bottom: Float)

    /**
     * 把座標轉換移到面板上，之後以面板的文字座標繪製。
     *
     * @param matrices 原點在面板所屬實體的座標轉換。
     * @param entityPosition 面板所屬實體的世界座標。
     */
    fun apply(matrices: PoseStack, entityPosition: Vec3) {
        val offset = origin.subtract(entityPosition)
        matrices.translate(offset.x, offset.y, offset.z)
        matrices.mulPose(rotation)
        matrices.scale(-scale, -scale, scale)
    }

    /**
     * 面板固定在畫面上時，把後面的牌桌調暗。要在面板之前畫，換頁時面板淡出淡入，暗幕維持不變。
     *
     * @param matrices 原點在面板所屬實體的座標轉換。
     * @param entityPosition 面板所屬實體的世界座標。
     * @param opacity 整段結算淡入淡出的不透明度，0 到 1。
     * @param consumers 接收暗幕頂點的繪製緩衝來源。
     */
    fun drawBackdrop(matrices: PoseStack, entityPosition: Vec3, opacity: Float, consumers: MultiBufferSource) {
        val area = backdrop ?: return
        val alpha = opacity * screenShare * BACKDROP_ALPHA
        if (alpha <= 0f) return
        val offset = area.center.subtract(entityPosition)
        matrices.pushPose()
        matrices.translate(offset.x, offset.y, offset.z)
        matrices.mulPose(area.rotation)
        WorldPanelRenderer.drawBackground(
            left = -area.halfWidth,
            top = -area.halfHeight,
            right = area.halfWidth,
            bottom = area.halfHeight,
            color = WorldPanelRenderer.withAlpha(0x000000, alpha),
            z = 0f,
            matrices = matrices,
            consumers = consumers,
        )
        matrices.popPose()
    }

    /**
     * 從鏡頭看出去的方向落在面板上的哪裡。
     *
     * @param camera 鏡頭的世界座標。
     * @param look 看出去的方向。
     * @return 面板上的位置，以文字座標表示。沒有落在面板的平面上時為 null。
     */
    fun pointOnPanel(camera: Vec3, look: Vec3): Pair<Float, Float>? = SettlementPanelGaze.pointOnPanel(
        offset = origin.subtract(camera).let { DiceAnimationVector(it.x, it.y, it.z) },
        look = DiceAnimationVector(look.x, look.y, look.z),
        up = axis(0f, 1f, 0f),
        left = axis(1f, 0f, 0f),
        scale = scale,
        normal = axis(0f, 0f, 1f),
    )

    /**
     * 面板的一個方向在世界中的方向。
     *
     * @param x X 分量。
     * @param y Y 分量。
     * @param z Z 分量。
     * @return 世界中的方向。
     */
    private fun axis(x: Float, y: Float, z: Float): DiceAnimationVector = rotation.transform(Vector3f(x, y, z)).let {
        DiceAnimationVector(it.x.toDouble(), it.y.toDouble(), it.z.toDouble())
    }

    /** 計算面板位置的入口。 */
    companion object {
        /** 暗幕的不透明度。看得出牌桌，但不會搶走面板的注意。 */
        private const val BACKDROP_ALPHA: Float = 0.45f

        /** 暗幕比畫面大多少，走路與受傷時畫面晃動也不露出邊緣。 */
        private const val BACKDROP_MARGIN: Double = 1.25

        /**
         * 計算面板這一幀的位置。
         *
         * @param dispatcher 提供鏡頭與一般面向鏡頭轉向的繪製器。
         * @param worldOrigin 面板在牌桌上方時的原點。
         * @param worldScale 面板在牌桌上方時，一個文字座標單位的世界長度。
         * @param tableId 面板所屬的牌桌。
         * @param bounds 面板佔用的範圍。null 時一律放在牌桌上方。
         * @return 面板的位置。
         */
        fun of(dispatcher: EntityRenderDispatcher, worldOrigin: Vec3, worldScale: Float, tableId: Uuid?, bounds: Bounds?): SettlementPanelPlacement {
            val rotation = UprightPanelFacing.rotation(dispatcher, worldOrigin)
            val view = tableId?.let(MouseModeHook::cameraView)
            if (view == null || bounds == null) return SettlementPanelPlacement(worldOrigin, rotation, worldScale)
            val framing = ScreenPanelFraming.of(
                shot = view.shot,
                aspect = view.aspect,
                halfWidth = bounds.halfWidth.toDouble(),
                top = bounds.top.toDouble(),
                bottom = bounds.bottom.toDouble(),
            )
            val screenOrigin = Vec3(framing.origin.x, framing.origin.y, framing.origin.z)
            return SettlementPanelPlacement(
                origin = worldOrigin.lerp(screenOrigin, view.progress),
                rotation = rotation.slerp(dispatcher.cameraFacingRotation(), view.progress.toFloat()),
                scale = Mth.lerp(view.progress.toFloat(), worldScale, framing.scale.toFloat()),
                screenShare = view.progress.toFloat(),
                backdrop = backdropOf(view, dispatcher.cameraFacingRotation()),
            )
        }

        /** 目前的鏡頭看出去，蓋住整個畫面的暗幕。 */
        private fun backdropOf(view: MouseModeCameraView, rotation: Quaternionf): Backdrop {
            val screen = ScreenPanelFraming.of(shot = view.shot, aspect = view.aspect, halfWidth = 1.0, top = -1.0, bottom = 1.0)
            val halfHeight = ScreenPanelFraming.screenHeight(view.shot) / 2 * BACKDROP_MARGIN
            return Backdrop(
                center = Vec3(screen.origin.x, screen.origin.y, screen.origin.z),
                rotation = Quaternionf(rotation),
                halfWidth = (halfHeight * view.aspect).toFloat(),
                halfHeight = halfHeight.toFloat(),
            )
        }

        /**
         * 牌桌的結算面板固定在畫面上的程度，與 [screenShare] 相同。量測面板大小時還沒有位置，先從這裡取得。
         *
         * @param tableId 牌桌識別碼。
         * @return 0 為在牌桌上方，1 為完全固定在畫面上。
         */
        fun screenShareOf(tableId: Uuid?): Float = tableId?.let(MouseModeHook::cameraView)?.progress?.toFloat() ?: 0f

        /**
         * 牌桌的結算面板是否固定在畫面上。這時面板所屬的實體不在畫面中也要繪製。
         *
         * @param tableId 牌桌識別碼。
         * @return 固定在畫面上時為 true。
         */
        fun followsScreen(tableId: Uuid?): Boolean = tableId?.let(MouseModeHook::cameraView) != null
    }
}
