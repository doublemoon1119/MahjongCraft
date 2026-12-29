package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabelColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabelText
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTileOrientationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model.MahjongTileModelLoadingPlugin
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.UnlitImageRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTilePreviewTexture
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileLabelRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.findFor
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.tilePreviewTexture
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileFaceProjection
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component
import org.joml.Matrix4f
import kotlin.math.roundToInt

/**
 * 所有 2D HUD、GUI 與面板牌面共用的材質及角落標籤 renderer。
 *
 * 呼叫端只決定位置、尺寸與方向。完整 UV、未知材質 fallback、`tile-labels-enabled`、forced label
 * 及標籤顏色均集中於此，避免不同 showcase 各自形成不一致的牌面。
 *
 * @property tileLabelRegistry 提供牌面角落標籤定義。
 * @property tileAssetRegistry 提供牌面資源的完整 namespace 與路徑映射。
 * @property clientConfigStore 提供標籤顯示設定。
 */
class MahjongTileFaceRenderer(
    private val tileLabelRegistry: TileLabelRegistry,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val clientConfigStore: MahjongClientConfigStore,
) {
    /**
     * 在 GUI 座標系繪製一張完整牌面。橫置時回傳實際佔用寬高。
     *
     * @param context GUI 繪製上下文。
     * @param assetKey 牌面資產 key。
     * @param x 牌面左上角 X 座標。
     * @param y 牌面左上角 Y 座標。
     * @param width 直立牌面的寬度。
     * @param height 直立牌面的高度。
     * @param orientation 牌面朝向。預設直立。
     * @param appearance 公開規則指定的牌組外觀，不依隱藏牌種選擇。
     */
    fun renderGui(
        context: GuiGraphics,
        assetKey: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        orientation: DecisionTileOrientationDto = DecisionTileOrientationDto.UPRIGHT,
        appearance: MinecraftTileSetAppearanceDefinition = BuiltInMinecraftTileAppearances.DEFAULT,
    ) {
        if (orientation == DecisionTileOrientationDto.UPRIGHT) {
            renderUprightGui(context, assetKey, x, y, width, height, appearance)
            return
        }
        context.pose().pushPose()
        if (orientation == DecisionTileOrientationDto.ROTATED_RIGHT) {
            context.pose().translate((x + height).toDouble(), y.toDouble(), 0.0)
            context.pose().mulPose(Axis.ZP.rotationDegrees(90f))
        } else {
            context.pose().translate(x.toDouble(), (y + width).toDouble(), 0.0)
            context.pose().mulPose(Axis.ZP.rotationDegrees(-90f))
        }
        renderUprightGui(context, assetKey, 0, 0, width, height, appearance)
        context.pose().popPose()
    }

    /**
     * 在 billboard／showcase 的局部座標繪製牌面 quad 與相同的角落標籤。
     *
     * @param assetKey 牌面資產 key。
     * @param centerX 牌面中心 X 座標。
     * @param centerY 牌面中心 Y 座標。
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @param alpha 顯示透明度，會限制在 0 到 1。
     * @param z 局部深度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供牌面與標籤頂點緩衝。
     * @param appearance 公開規則指定的牌組外觀，不依隱藏牌種選擇。
     */
    fun renderWorldPanel(
        assetKey: String,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        alpha: Float,
        z: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition = BuiltInMinecraftTileAppearances.DEFAULT,
    ) {
        val preview = resolvePreviewTexture(assetKey, appearance)
        val buffer = consumers.getBuffer(UnlitImageRenderType.get(resourceId(preview.resourceId)))
        val matrix = matrices.last().pose()
        val left = centerX - width / 2f
        val right = centerX + width / 2f
        val top = centerY - height / 2f
        val bottom = centerY + height / 2f
        val opacity = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        fun vertex(x: Float, y: Float, u: Float, v: Float) {
            buffer.addVertex(matrix, x, y, z).setColor(255, 255, 255, opacity).setUv(u, v)
                .setLight(LightTexture.FULL_BRIGHT).finishVertex()
        }
        vertex(left, top, preview.u0, preview.v0)
        vertex(right, top, preview.u1, preview.v0)
        vertex(right, bottom, preview.u1, preview.v1)
        vertex(left, bottom, preview.u0, preview.v1)
        val label = tileLabelRegistry.findFor(assetKey, tileAssetRegistry) ?: return
        if (!clientConfigStore.current.tileLabelsEnabled && !label.forced) return
        label.topLeft?.let { renderWorldLabel(it, left, right, top, width, height, alpha, false, z, matrices, consumers) }
        label.topRight?.let { renderWorldLabel(it, left, right, top, width, height, alpha, true, z, matrices, consumers) }
    }

    /**
     * 把牌面圖案平放在桌面上畫出，牌面大小與牌相同。
     *
     * @param assetKey 牌面資產 key。
     * @param projection 圖案的朝向與濃淡，位置由 [matrices] 決定。
     * @param size 牌的大小。
     * @param matrices 原點已移到圖案中心的模型矩陣，X、Y、Z 與世界座標的方向相同。會保留呼叫後的旋轉。
     * @param consumers 提供牌面與標籤頂點緩衝。
     * @param appearance 公開規則指定的牌組外觀，不依隱藏牌種選擇。
     */
    internal fun renderTableProjection(
        assetKey: String,
        projection: TileFaceProjection,
        size: MahjongTileSize,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition = BuiltInMinecraftTileAppearances.DEFAULT,
    ) {
        matrices.translate(0.0, PROJECTION_LIFT, 0.0)
        // 轉成 X 往圖案右邊、Y 往圖案下緣、Z 往桌面下方。
        matrices.mulPose(Axis.YP.rotationDegrees(-projection.yawDegrees))
        matrices.mulPose(Axis.XP.rotationDegrees(90f))
        renderWorldPanel(
            assetKey = assetKey,
            centerX = 0f,
            centerY = 0f,
            width = size.width.toFloat(),
            height = size.height.toFloat(),
            alpha = projection.opacity,
            z = 0f,
            matrices = matrices,
            consumers = consumers,
            appearance = appearance,
        )
    }

    /**
     * 在 ItemRenderer 已完成的牌模型印刷面上疊加共用角落標籤。
     *
     * @param assetKey 牌面資產 key。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供標籤頂點緩衝。
     * @param light 世界光照值。
     */
    fun renderModelLabels(
        assetKey: String,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        val label = tileLabelRegistry.findFor(assetKey, tileAssetRegistry) ?: return
        if (!clientConfigStore.current.tileLabelsEnabled && !label.forced) return
        label.topLeft?.let { renderModelLabel(it, true, matrices, consumers, light) }
        label.topRight?.let { renderModelLabel(it, false, matrices, consumers, light) }
    }

    /**
     * 在 3D 牌模型的一角繪製標籤文字，固定印在左上或右上角。
     *
     * @param label 標籤內容與顏色。
     * @param isLeft 是否靠左側對齊。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供文字頂點緩衝。
     * @param light 世界光照值。
     */
    private fun renderModelLabel(
        label: TileLabelText,
        isLeft: Boolean,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        val renderer = Minecraft.getInstance().font
        val metrics = tileLabelMetrics(MahjongTileEntity.TILE_WIDTH, MahjongTileEntity.TILE_HEIGHT)
        matrices.pushPose()
        val halfWidth = MahjongTileEntity.TILE_WIDTH / 2.0
        val halfHeight = MahjongTileEntity.TILE_HEIGHT / 2.0
        matrices.translate(
            if (isLeft) halfWidth - metrics.marginX else -halfWidth + metrics.marginX,
            halfHeight - metrics.marginY,
            -(MahjongTileEntity.TILE_DEPTH / 2.0) - MODEL_LABEL_SURFACE_OFFSET,
        )
        matrices.mulPose(Axis.YP.rotationDegrees(180f))
        matrices.scale(metrics.scale, -metrics.scale, metrics.scale)
        val originX = if (isLeft) 0f else -renderer.width(label.text).toFloat()
        drawLabelWithOutline(
            renderer = renderer,
            label = label,
            x = originX,
            y = 0f,
            matrix = matrices.last().pose(),
            consumers = consumers,
            light = light,
        )
        matrices.popPose()
    }

    /**
     * 在世界面板牌面的指定角落繪製標籤。縮放與邊距依實際牌面高寬換算，與 [renderModelLabel] 使用相同比例。
     *
     * @param label 標籤內容與顏色。
     * @param left 牌面左緣。
     * @param right 牌面右緣。
     * @param top 牌面上緣。
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @param alpha 標籤透明度。
     * @param alignRight 是否靠右側對齊。
     * @param z 標籤所在深度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供文字頂點緩衝。
     */
    private fun renderWorldLabel(
        label: TileLabelText,
        left: Float,
        right: Float,
        top: Float,
        width: Float,
        height: Float,
        alpha: Float,
        alignRight: Boolean,
        z: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val renderer = Minecraft.getInstance().font
        val metrics = tileLabelMetrics(width, height)
        val textWidth = renderer.width(label.text) * metrics.scale
        val x = if (alignRight) right - metrics.marginX - textWidth else left + metrics.marginX
        matrices.pushPose()
        matrices.translate(x.toDouble(), (top + metrics.marginY).toDouble(), (z - WORLD_LABEL_Z_OFFSET).toDouble())
        matrices.scale(metrics.scale, metrics.scale, 1f)
        drawLabelWithOutline(
            renderer = renderer,
            label = label,
            x = 0f,
            y = 0f,
            matrix = matrices.last().pose(),
            consumers = consumers,
            light = LightTexture.FULL_BRIGHT,
            alpha = alpha,
        )
        matrices.popPose()
    }

    /**
     * 繪製未旋轉材質與同一牌面座標系內的角落標籤。
     *
     * @param context GUI 繪製上下文。
     * @param assetKey 牌面資產 key。
     * @param x 牌面左上角 X 座標。
     * @param y 牌面左上角 Y 座標。
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @param appearance 公開規則指定的牌組外觀。
     */
    private fun renderUprightGui(
        context: GuiGraphics,
        assetKey: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        appearance: MinecraftTileSetAppearanceDefinition,
    ) {
        val preview = resolvePreviewTexture(assetKey, appearance)
        // 平面預覽貼圖可帶半透明像素（例如透明牌墊的白底），繪製時開啟混合；不透明貼圖不受影響。
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        context.blit(
            resourceId(preview.resourceId),
            x,
            y,
            width,
            height,
            preview.u0 * UV_DRAW_SCALE,
            preview.v0 * UV_DRAW_SCALE,
            ((preview.u1 - preview.u0) * UV_DRAW_SCALE).roundToInt(),
            ((preview.v1 - preview.v0) * UV_DRAW_SCALE).roundToInt(),
            UV_DRAW_SCALE,
            UV_DRAW_SCALE,
        )
        RenderSystem.disableBlend()
        val label = tileLabelRegistry.findFor(assetKey, tileAssetRegistry) ?: return
        if (!clientConfigStore.current.tileLabelsEnabled && !label.forced) return
        label.topLeft?.let { renderGuiLabel(context, it, x, y, width, height, alignRight = false) }
        label.topRight?.let { renderGuiLabel(context, it, x, y, width, height, alignRight = true) }
    }

    /**
     * 在 GUI 牌面的指定角落繪製標籤。縮放與邊距按牌面實際尺寸換算，與世界中的麻將牌保持相同比例（見 [renderModelLabel]）。
     *
     * @param context GUI 繪製上下文。
     * @param label 標籤內容與顏色。
     * @param x 牌面左上角 X 座標。
     * @param y 牌面左上角 Y 座標。
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @param alignRight 是否靠右側對齊。
     */
    private fun renderGuiLabel(context: GuiGraphics, label: TileLabelText, x: Int, y: Int, width: Int, height: Int, alignRight: Boolean) {
        val renderer = Minecraft.getInstance().font
        val metrics = tileLabelMetrics(width.toFloat(), height.toFloat())
        val labelWidth = renderer.width(label.text) * metrics.scale
        val drawX = if (alignRight) x + width - metrics.marginX - labelWidth else x + metrics.marginX
        context.pose().pushPose()
        context.pose().translate(drawX.toDouble(), (y + metrics.marginY).toDouble(), LABEL_Z)
        context.pose().scale(metrics.scale, metrics.scale, 1f)
        drawLabelWithOutline(
            renderer = renderer,
            label = label,
            x = 0f,
            y = 0f,
            matrix = context.pose().last().pose(),
            consumers = context.bufferSource(),
            light = LightTexture.FULL_BRIGHT,
        )
        context.pose().popPose()
        // 與原版繪製文字相同，立即送出暫存的文字，讓標籤套用目前的裁切範圍與繪製順序。
        context.flush()
    }

    /**
     * 使用原版字型描邊管線繪製牌面輔助標籤。
     *
     * @param renderer Minecraft 字型 renderer。
     * @param label 標籤內容與顏色。
     * @param x 文字基準 X 座標。
     * @param y 文字基準 Y 座標。
     * @param matrix 目前的變換矩陣。
     * @param consumers 提供文字頂點緩衝。
     * @param light 世界光照值。
     * @param alpha 顯示透明度。
     */
    private fun drawLabelWithOutline(
        renderer: Font,
        label: TileLabelText,
        x: Float,
        y: Float,
        matrix: Matrix4f,
        consumers: MultiBufferSource,
        light: Int,
        alpha: Float = 1f,
    ) {
        renderer.drawInBatch8xOutline(
            Component.literal(label.text).visualOrderText,
            x,
            y,
            WorldPanelRenderer.withAlpha(label.color.toArgb(), alpha),
            WorldPanelRenderer.withAlpha(LABEL_OUTLINE_COLOR, alpha),
            matrix,
            consumers,
            light,
        )
    }

    /**
     * 依牌面顯示尺寸統一換算標籤縮放與邊距，供 GUI、世界面板與模型渲染路徑共用，避免公式漂移。
     *
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @return 供不同渲染路徑共用的標籤尺寸參數。
     */
    private fun tileLabelMetrics(width: Float, height: Float): TileLabelMetrics = TileLabelMetrics(
        scale = height * LABEL_SCALE_PER_HEIGHT,
        marginX = width * MODEL_LABEL_MARGIN_RATIO,
        marginY = height * MODEL_LABEL_MARGIN_RATIO,
    )

    /**
     * 一次標籤縮放與邊距換算的結果。
     *
     * @property scale 文字縮放倍率。
     * @property marginX 水平邊距。
     * @property marginY 垂直邊距。
     */
    private data class TileLabelMetrics(val scale: Float, val marginX: Float, val marginY: Float)

    /**
     * 解析牌面預覽。指定資源不存在時使用同牌組的未知牌正面，整組無效時使用內建外觀。
     *
     * @param assetKey 請求的牌面資產 key。
     * @param appearance 公開規則指定的牌組外觀。
     * @return 可載入的貼圖與正規化 UV 範圍。
     */
    private fun resolvePreviewTexture(assetKey: String, appearance: MinecraftTileSetAppearanceDefinition): MinecraftTilePreviewTexture {
        val effectiveAppearance = MahjongTileModelLoadingPlugin.effectiveAppearance(appearance)
        val requested = tilePreviewTexture(assetKey, tileAssetRegistry, effectiveAppearance)
        val requestedId = resourceId(requested.resourceId)
        return if (Minecraft.getInstance().resourceManager.getResource(requestedId).isPresent) {
            requested
        } else {
            val unknownPreview = MinecraftTilePreviewTexture(effectiveAppearance.unknownFaceTextureId, 0f, 0f, 1f, 1f)
            if (Minecraft.getInstance().resourceManager.getResource(resourceId(unknownPreview.resourceId)).isPresent) {
                unknownPreview
            } else {
                MinecraftTilePreviewTexture(BuiltInMinecraftTileAppearances.DEFAULT.unknownFaceTextureId, 0f, 0f, 1f, 1f)
            }
        }
    }

    private companion object {
        /** 平放的圖案離桌面多高，避免與桌面重疊閃爍。 */
        const val PROJECTION_LIFT = 0.003

        /** 將正規化 UV 換算為原版繪圖 API 的參考刻度。不限制實際貼圖解析度。 */
        const val UV_DRAW_SCALE = 1024

        const val LABEL_Z = 10.0
        const val WORLD_LABEL_Z_OFFSET = 0.001f
        const val MODEL_LABEL_SURFACE_OFFSET = 0.0005
        const val LABEL_OUTLINE_COLOR: Int = 0xFFC6C9C3.toInt()
        const val MODEL_LABEL_MARGIN_RATIO = 0.08f
        const val MODEL_LABEL_SCALE = 0.004f

        /**
         * 依牌面高度換算標籤縮放的比例常數，直接從真正放置在世界中的麻將牌反推（[MODEL_LABEL_SCALE]
         * 除以其固定世界高度 [MahjongTileEntity.TILE_HEIGHT]）——GUI 與世界面板的牌面尺寸各自使用不同
         * 的本地單位系統，但「標籤高度佔牌面高度的比例」本身跟單位系統無關，套用同一個比例常數就能讓
         * 不論面板把牌畫得多大或多小，標籤觀感都跟真正放置的麻將牌一致。
         */
        val LABEL_SCALE_PER_HEIGHT: Float = MODEL_LABEL_SCALE / MahjongTileEntity.TILE_HEIGHT
    }
}

/**
 * 將共用標籤顏色轉成 GUI ARGB。
 *
 * @return 此標籤顏色的不透明 ARGB 值。
 */
private fun TileLabelColor.toArgb(): Int = when (this) {
    TileLabelColor.BLACK -> 0xFF000000.toInt()
    TileLabelColor.RED -> 0xFFFF0000.toInt()
}
