package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.ShaderShadowPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.immediateBuffers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.withIdentityModelView
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Camera
import org.joml.Matrix3f
import org.joml.Matrix4f

/**
 * 畫出手牌投影在桌面上的牌面，見 [ClientHandTileLayoutController.projectedFaces]。
 *
 * - 在桌子畫完、實體還沒畫時畫（[ClientEvents.onWorldRenderBeforeEntities]），之後畫的透明牌才透得出投影。
 * - 牌面固定以最高亮度繪製，暗處仍可閱讀。
 * - 光影的陰影那一輪不畫，投影不會在桌面投下影子。
 *
 * @property layout 提供每一幀的投影。
 * @property faces 繪製牌面與角落標籤。
 * @property tileAssetRegistry 牌面素材的登記。
 * @property appearances 規則指定的牌組外觀，與手牌使用同一套牌面。
 */
class TileFaceProjectionPass(
    private val layout: ClientHandTileLayoutController,
    private val faces: MahjongTileFaceRenderer,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val appearances: ClientTileAppearanceResolver,
) {
    /** 在實體之前繪製時使用的緩衝。原版的緩衝這時可能有其他模組還沒畫的內容，不能替它們提早畫出。 */
    private val buffers by lazy { immediateBuffers(BUFFER_CAPACITY) }

    /** 最近一幀畫了幾張牌面。 */
    var drawnFaces: Int = 0
        private set

    /**
     * 登記繪製的時間點。
     *
     * @param events 用戶端事件。
     */
    fun register(events: ClientEvents) {
        events.onWorldRenderStart { drawnFaces = 0 }
        events.onWorldRenderBeforeEntities(::drawBeforeEntities)
    }

    /**
     * 在實體之前畫出所有投影。
     *
     * @param cameraRotation 把以鏡頭為原點的世界座標轉成鏡頭方向的座標轉換。
     * @param camera 攝影機。
     */
    private fun drawBeforeEntities(cameraRotation: Matrix4f, camera: Camera) {
        val projected = layout.projectedFaces
        if (projected.isEmpty() || ShaderShadowPass.active()) return
        val eye = camera.position
        withIdentityModelView {
            projected.forEach { tile ->
                val center = tile.projection.center
                val matrices = PoseStack()
                matrices.last().pose().set(cameraRotation)
                matrices.last().normal().set(Matrix3f(cameraRotation))
                matrices.translate(center.x - eye.x, center.y + TABLE_LIFT - eye.y, center.z - eye.z)
                // 轉成 X 往圖案右邊、Y 往圖案下緣、Z 往桌面下方。
                matrices.mulPose(Axis.YP.rotationDegrees(-tile.projection.yawDegrees))
                matrices.mulPose(Axis.XP.rotationDegrees(90f))
                faces.renderWorldPanel(
                    assetKey = tile.face.toAssetKey(tileAssetRegistry),
                    centerX = 0f,
                    centerY = 0f,
                    width = tile.size.width.toFloat(),
                    height = tile.size.height.toFloat(),
                    alpha = tile.projection.opacity,
                    z = 0f,
                    matrices = matrices,
                    consumers = buffers,
                    appearance = appearances.resolve(tile.tableId),
                )
            }
            buffers.endBatch()
        }
        drawnFaces = projected.size
    }

    private companion object {
        /** 圖案離桌面多高，避免與桌面重疊閃爍。 */
        const val TABLE_LIFT = 0.003

        /** 繪製緩衝的起始容量。 */
        const val BUFFER_CAPACITY = 16 * 1024
    }
}
