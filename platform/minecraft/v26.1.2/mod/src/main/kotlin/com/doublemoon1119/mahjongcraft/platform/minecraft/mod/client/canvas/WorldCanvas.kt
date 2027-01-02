package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.EntityShadows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.FULL_BRIGHT_LIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ResourceModel
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.QuadInstance
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.model.Model
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.block.BlockModelRenderState
import net.minecraft.client.renderer.block.BlockModelResolver
import net.minecraft.client.renderer.block.model.BlockDisplayContext
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.resources.model.geometry.BakedQuad
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB

/** 不改變貼圖顏色的白色。 */
private const val OPAQUE_WHITE = -1

/**
 * 繪製世界中內容的環境。
 *
 * - 原版送出世界內容的方式在不同 Minecraft 版本不同，共用的程式只使用這裡的方法。
 * - 每個方法都以呼叫當下的座標轉換繪製，之後再改變 [PoseStack] 不影響已送出的內容。
 *
 * @property sink 內容實際送到哪裡。
 * @property glint 附魔光暈的畫法。
 * @property tint 乘上每個頂點的 ARGB 顏色。
 */
open class WorldCanvas internal constructor(
    private val sink: WorldSink,
    private val glint: Glint = Glint.NONE,
    private val tint: Int = OPAQUE_WHITE,
) {
    /**
     * 把內容交給原版收集、等原版畫實體時才畫的環境。
     *
     * @param collector 原版的收集器。
     */
    constructor(collector: SubmitNodeCollector) : this(DeferredWorldSink(collector))

    /**
     * 畫出自訂圖形。
     *
     * [draw] 不一定在這個方法返回之前執行，所以只能使用傳入的座標轉換與事先算好的值，不得讀取或改變 [matrices]、
     * 實體與世界的狀態，也不得在裡面再送出其他內容。
     *
     * @param matrices 目前的座標轉換。
     * @param layer 繪製方式。
     * @param draw 依 [layer] 的頂點格式寫入頂點。
     */
    fun geometry(matrices: PoseStack, layer: WorldLayer, draw: (PoseStack.Pose, VertexConsumer) -> Unit) {
        if (glint != Glint.ONLY) {
            sink.geometry(matrices, layer) { pose, consumer -> draw(pose, if (tint == OPAQUE_WHITE) consumer else TintedVertexConsumer(consumer, tint)) }
        }
        if (glint != Glint.NONE) sink.geometry(matrices, RenderTypes.entityGlint(), draw)
    }

    /**
     * 畫出長方體的邊線。
     *
     * @param box 長方體。
     * @param red 紅色，0 到 1。
     * @param green 綠色，0 到 1。
     * @param blue 藍色，0 到 1。
     * @param alpha 不透明度，0 到 1。
     * @param matrices 目前的座標轉換。
     */
    fun lineBox(box: AABB, red: Float, green: Float, blue: Float, alpha: Float, matrices: PoseStack) {
        val color = ARGB.colorFromFloat(alpha, red, green, blue)
        val width = Minecraft.getInstance().window.appropriateLineWidth
        geometry(matrices, RenderTypes.lines()) { pose, consumer ->
            fun vertex(x: Double, y: Double, z: Double, normalX: Float, normalY: Float, normalZ: Float) {
                consumer.addVertex(pose, x.toFloat(), y.toFloat(), z.toFloat()).setColor(color).setNormal(pose, normalX, normalY, normalZ).setLineWidth(width)
            }
            listOf(box.minY, box.maxY).forEach { y ->
                listOf(box.minZ, box.maxZ).forEach { z ->
                    vertex(box.minX, y, z, 1f, 0f, 0f)
                    vertex(box.maxX, y, z, 1f, 0f, 0f)
                }
                listOf(box.minX, box.maxX).forEach { x ->
                    vertex(x, y, box.minZ, 0f, 0f, 1f)
                    vertex(x, y, box.maxZ, 0f, 0f, 1f)
                }
            }
            listOf(box.minX, box.maxX).forEach { x ->
                listOf(box.minZ, box.maxZ).forEach { z ->
                    vertex(x, box.minY, z, 0f, 1f, 0f)
                    vertex(x, box.maxY, z, 0f, 1f, 0f)
                }
            }
        }
    }

    /**
     * 畫出物品。附魔光暈依物品本身決定，亮度與不透明度不改變。
     *
     * @param stack 物品。
     * @param mode 物品出現的位置。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     * @param level 物品所在的世界。不在世界中時為 null。
     * @param seed 物品模型的隨機種子。
     */
    fun item(stack: ItemStack, mode: ItemDisplayContext, light: Int, matrices: PoseStack, level: Level?, seed: Int) {
        val state = ItemStackRenderState()
        Minecraft.getInstance().itemModelResolver.updateForTopItem(state, stack, mode, level, null, seed)
        if (!state.isEmpty) sink.vanilla { state.submit(matrices, it, light, OverlayTexture.NO_OVERLAY, 0) }
    }

    /**
     * 畫出單一方塊。
     *
     * @param state 方塊狀態。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun block(state: BlockState, light: Int, matrices: PoseStack) {
        val model = BlockModelRenderState()
        BlockModelResolver(Minecraft.getInstance().modelManager).update(model, state, BLOCK_DISPLAY_CONTEXT)
        if (!model.isEmpty) sink.vanilla { model.submit(matrices, it, light, OverlayTexture.NO_OVERLAY, 0) }
    }

    /**
     * 畫出由資源包模型烘焙成的模型，不套用物品的顯示位置。
     *
     * @param model 模型。
     * @param light 光照值。
     * @param overlay 受傷閃紅等覆蓋效果的值。
     * @param matrices 目前的座標轉換。
     * @param layer 依模型貼圖所在的圖集決定繪製方式。
     */
    fun bakedModel(model: ResourceModel, light: Int, overlay: Int, matrices: PoseStack, layer: (Identifier) -> WorldLayer) {
        val instance = QuadInstance().apply {
            setColor(OPAQUE_WHITE)
            setLightCoords(light)
            setOverlayCoords(overlay)
        }
        // 讀不到的圖片由方塊圖集的紫黑格代替，與模型其他部分不在同一個圖集。它不透明，所以先畫，才不會被半透明的部分擋住。
        val (missing, present) = model.quads.partition { it.materialInfo().sprite().contents().name() == MissingTextureAtlasSprite.getLocation() }
        (missing.groupBy(::atlasOf).entries + present.groupBy(::atlasOf).entries).forEach { (atlas, quads) ->
            geometry(matrices, layer(atlas)) { pose, consumer -> quads.forEach { consumer.putBakedQuad(pose, it, instance) } }
        }
    }

    /** [quad] 的圖片所在的圖集。 */
    private fun atlasOf(quad: BakedQuad): Identifier = quad.materialInfo().sprite().atlasLocation()

    /**
     * 畫出實體模型，以目前各部位的角度繪製。
     *
     * @param model 模型。
     * @param layer 繪製方式。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun model(model: Model<*>, layer: WorldLayer, light: Int, matrices: PoseStack) = recorded(matrices, layer) { model.renderToBuffer(matrices, it, light, OverlayTexture.NO_OVERLAY, OPAQUE_WHITE) }

    /**
     * 畫出實體模型的一個部位，以目前的角度繪製。
     *
     * @param part 部位。
     * @param layer 繪製方式。
     * @param light 光照值。
     * @param color ARGB 顏色，與貼圖相乘。
     * @param matrices 目前的座標轉換。
     */
    fun modelPart(part: ModelPart, layer: WorldLayer, light: Int, color: Int, matrices: PoseStack) = recorded(matrices, layer) { part.render(matrices, it, light, OverlayTexture.NO_OVERLAY, color) }

    /**
     * 以原版的繪製器畫出實體。設定了 [EntityOpacity] 時畫成半透明。
     *
     * @param entity 實體。
     * @param x 水平位置。
     * @param y 垂直位置。
     * @param z 水平位置。
     * @param yaw 朝向。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun entity(entity: Entity, x: Double, y: Double, z: Double, yaw: Float, light: Int, matrices: PoseStack) {
        val client = Minecraft.getInstance()
        val state = client.entityRenderDispatcher.extractEntity(entity, 1f)
        state.lightCoords = light
        if (state is CanvasEntityRenderState<*>) state.yaw = yaw
        if (EntityShadows.hidden) state.shadowPieces.clear()
        val camera = client.gameRenderer.gameRenderState.levelRenderState.cameraRenderState
        val alpha = EntityOpacity.current
        sink.vanilla { collector ->
            client.entityRenderDispatcher.submit(state, camera, x, y, z, matrices, if (alpha == null) collector else FadedSubmitCollector(collector, alpha))
        }
    }

    /**
     * 畫出沒有陰影的文字。
     *
     * @param text 文字。
     * @param x 左側位置。
     * @param y 上側位置。
     * @param color ARGB 顏色。
     * @param matrices 目前的座標轉換。
     */
    fun text(text: Component, x: Float, y: Float, color: Int, matrices: PoseStack) = sink.text(
        matrices = matrices,
        line = WorldText(text = text.visualOrderText, x = x, y = y, color = color, outlineColor = 0, light = FULL_BRIGHT_LIGHT),
    )

    /**
     * 畫出有外框的文字。
     *
     * @param text 文字。
     * @param x 左側位置。
     * @param y 上側位置。
     * @param color 文字的 ARGB 顏色。
     * @param outlineColor 外框的 ARGB 顏色。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun outlinedText(text: Component, x: Float, y: Float, color: Int, outlineColor: Int, light: Int, matrices: PoseStack) = sink.text(
        matrices = matrices,
        line = WorldText(text = text.visualOrderText, x = x, y = y, color = color, outlineColor = outlineColor, light = light),
    )

    /** 之後的圖形與模型疊上附魔光暈的環境。 */
    fun withGlint(): WorldCanvas = WorldCanvas(sink = sink, glint = Glint.OVER, tint = tint)

    /** 之後的圖形與模型只畫出附魔光暈、不畫出本身的環境。 */
    fun glintOnly(): WorldCanvas = WorldCanvas(sink = sink, glint = Glint.ONLY, tint = tint)

    /**
     * 之後的圖形與模型改變亮度與不透明度的環境。
     *
     * @param brightness 亮度，0 到 1。
     * @param opacity 不透明度，0 到 1。繪製方式必須支援半透明。
     */
    fun scaled(brightness: Float = 1f, opacity: Float = 1f): WorldCanvas = WorldCanvas(
        sink = sink,
        glint = glint,
        tint = ARGB.multiply(tint, ARGB.colorFromFloat(opacity, brightness, brightness, brightness)),
    )

    /**
     * 送出以原版方式繪製的內容，供同樣只屬於這個版本的程式使用。
     *
     * @param submit 把內容交給原版的收集器。在返回之前執行。
     */
    internal fun vanilla(submit: (SubmitNodeCollector) -> Unit) = sink.vanilla(submit)

    /**
     * 先算好模型的頂點再送出。模型各部位的角度會改變，不能等到真正繪製時才計算。
     *
     * @param matrices 目前的座標轉換。
     * @param layer 繪製方式。
     * @param render 把模型寫進緩衝，頂點已套用座標轉換。
     */
    private inline fun recorded(matrices: PoseStack, layer: WorldLayer, render: (VertexConsumer) -> Unit) {
        val vertices = RecordedVertices().also(render)
        geometry(matrices, layer) { _, consumer -> vertices.replay(consumer) }
    }

    /** 附魔光暈的畫法。 */
    internal enum class Glint {
        /** 不畫光暈。 */
        NONE,

        /** 疊在內容上。 */
        OVER,

        /** 只畫光暈，不畫內容。 */
        ONLY,
    }

    private companion object {
        /** 原版選擇方塊模型時使用的用途。 */
        val BLOCK_DISPLAY_CONTEXT: BlockDisplayContext = BlockDisplayContext.create()
    }
}
