package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.BatchedWorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.ShaderShadowPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ViewMatrices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.eye
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.framePartialTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.withIdentityModelView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.AABB
import org.joml.FrustumIntersection
import org.joml.Matrix3f
import org.joml.Matrix4f

/**
 * 畫出世界中所有的桌面局況面板。
 *
 * - 在桌子畫完、實體還沒畫時畫（[ClientEvents.onWorldRenderBeforeEntities]）。面板貼著桌面，後面只有桌子，
 *   之後畫的半透明牌才透得出面板。
 * - 使用光影包時也在同一個時間點畫，因此和桌子一樣會有影子與明暗。文字與底色固定以最高亮度繪製，暗處仍可閱讀。
 * - 光影的陰影那一輪不畫面板，面板不在桌面投下影子。
 *
 * @property panel 繪製面板的內容。
 */
class TableStatusPanelPass(private val panel: TableStatusPanelRenderer) {
    /** 這一幀已經畫好的面板，以實體的執行期編號記錄。 */
    private val drawn = mutableSetOf<Int>()

    /** 在實體之前繪製時使用的緩衝。原版的緩衝這時可能有其他模組還沒畫的內容，不能替它們提早畫出。 */
    private val canvas by lazy { BatchedWorldCanvas.separate(BUFFER_CAPACITY) }

    /**
     * 登記繪製的時間點。
     *
     * @param events 用戶端事件。
     */
    fun register(events: ClientEvents) {
        events.onWorldRenderStart { drawn.clear() }
        events.onWorldRenderBeforeEntities(::drawBeforeEntities)
    }

    /**
     * 面板最近一幀是否在實體之前畫好。
     *
     * @param entity 面板。
     * @return 在實體之前畫好時為 true。
     */
    fun drawnBeforeEntities(entity: MahjongTableStatusEntity): Boolean = entity.id in drawn

    /**
     * 在實體之前畫出所有面板。
     *
     * @param cameraRotation 把以鏡頭為原點的世界座標轉成鏡頭方向的座標轉換。
     * @param camera 攝影機。
     */
    private fun drawBeforeEntities(cameraRotation: Matrix4f, camera: Camera) {
        if (!panel.isEnabled || ShaderShadowPass.active()) return
        val client = Minecraft.getInstance()
        val eye = camera.eye
        val view = FrustumIntersection(ViewMatrices.projection().mul(cameraRotation))
        val panels = client.level?.entitiesForRendering()
            ?.filterIsInstance<MahjongTableStatusEntity>()
            ?.filter { it.shouldRender(eye.x, eye.y, eye.z) && view.sees(it.visibleBounds().inflate(CULLING_MARGIN).move(eye.reverse())) }
            .orEmpty()
        if (panels.isEmpty()) return
        val tickDelta = client.framePartialTick
        withIdentityModelView {
            panels.forEach { entity ->
                val offset = entity.getPosition(tickDelta).subtract(eye)
                val matrices = PoseStack()
                matrices.last().pose().set(cameraRotation)
                matrices.last().normal().set(Matrix3f(cameraRotation))
                matrices.translate(offset.x, offset.y, offset.z)
                panel.render(content = contentOf(entity, camera, tickDelta), matrices = matrices, canvas = canvas)
                drawn += entity.id
            }
            canvas.flush()
        }
    }

    /**
     * 面板目前要顯示的內容。
     *
     * @param entity 面板。
     * @param camera 攝影機，決定文字朝哪一側。
     * @param tickDelta 這一幀在兩個 tick 之間的進度。
     * @return 內容。
     */
    private fun contentOf(entity: MahjongTableStatusEntity, camera: Camera, tickDelta: Float): TableStatusPanelContent {
        val eye = camera.eye
        val pages = TableStatusPages.of(entity.lines, hasObjects = entity.centerEntityIds.isNotEmpty())
        return TableStatusPanelContent(
            seats = entity.seats,
            dealerSeat = entity.dealerSeat,
            tableFacing = entity.tableFacing,
            page = pages.pageAt(entity.page),
            remainingCount = pages.remainingCount,
            viewerYaw = TableStatusPanelRenderer.viewerYaw(eye.x - entity.x, eye.z - entity.z),
            turnOpacity = { seat -> entity.turnFade.opacityOf(seat, tickDelta) },
        )
    }

    /**
     * 範圍是否有任何部分在畫面內。
     *
     * @param box 以鏡頭為原點的範圍。
     * @return 在畫面內時為 true。
     */
    private fun FrustumIntersection.sees(box: AABB): Boolean = testAab(
        box.minX.toFloat(),
        box.minY.toFloat(),
        box.minZ.toFloat(),
        box.maxX.toFloat(),
        box.maxY.toFloat(),
        box.maxZ.toFloat(),
    )

    private companion object {
        /** 判斷是否在畫面內時，範圍往外多算幾格，與原版相同。 */
        const val CULLING_MARGIN = 0.5

        /** 繪製緩衝的起始容量，足夠放下一個面板。 */
        const val BUFFER_CAPACITY = 16 * 1024
    }
}
