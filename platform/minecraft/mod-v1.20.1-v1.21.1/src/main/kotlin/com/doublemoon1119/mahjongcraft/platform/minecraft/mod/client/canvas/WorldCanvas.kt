package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.model.Model
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.ItemRenderer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.resources.model.BakedModel
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.inventory.InventoryMenu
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
 * @property consumers 這個版本的原版繪製緩衝來源，供同樣只屬於特定版本的程式使用。
 */
open class WorldCanvas(val consumers: MultiBufferSource) {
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
    fun geometry(matrices: PoseStack, layer: WorldLayer, draw: (PoseStack.Pose, VertexConsumer) -> Unit) = draw(matrices.last(), consumers.getBuffer(layer))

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
    fun lineBox(box: AABB, red: Float, green: Float, blue: Float, alpha: Float, matrices: PoseStack) = LevelRenderer.renderLineBox(matrices, consumers.getBuffer(RenderType.lines()), box, red, green, blue, alpha)

    /**
     * 畫出物品。
     *
     * @param stack 物品。
     * @param mode 物品出現的位置。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     * @param level 物品所在的世界。不在世界中時為 null。
     * @param seed 物品模型的隨機種子。
     */
    fun item(stack: ItemStack, mode: ItemDisplayContext, light: Int, matrices: PoseStack, level: Level?, seed: Int) = Minecraft.getInstance().itemRenderer.renderStatic(stack, mode, light, OverlayTexture.NO_OVERLAY, matrices, consumers, level, seed)

    /**
     * 畫出單一方塊。
     *
     * @param state 方塊狀態。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun block(state: BlockState, light: Int, matrices: PoseStack) = Minecraft.getInstance().blockRenderer.renderSingleBlock(state, matrices, consumers, light, OverlayTexture.NO_OVERLAY)

    /**
     * 畫出由資源包模型烘焙成的模型，不套用物品的顯示位置。
     *
     * @param model 模型。
     * @param light 光照值。
     * @param overlay 受傷閃紅等覆蓋效果的值。
     * @param matrices 目前的座標轉換。
     * @param layer 依模型貼圖所在的圖集決定繪製方式。
     */
    fun bakedModel(model: BakedModel, light: Int, overlay: Int, matrices: PoseStack, layer: (Identifier) -> WorldLayer) = Minecraft.getInstance().itemRenderer.renderModelLists(
        model,
        ItemStack.EMPTY,
        light,
        overlay,
        matrices,
        consumers.getBuffer(layer(InventoryMenu.BLOCK_ATLAS)),
    )

    /**
     * 畫出實體模型，以目前各部位的角度繪製。
     *
     * @param model 模型。
     * @param layer 繪製方式。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun model(model: Model, layer: WorldLayer, light: Int, matrices: PoseStack) = model.renderToBuffer(pose = matrices, buffer = consumers.getBuffer(layer), light = light, overlay = OverlayTexture.NO_OVERLAY, color = OPAQUE_WHITE)

    /**
     * 畫出實體模型的一個部位，以目前的角度繪製。
     *
     * @param part 部位。
     * @param layer 繪製方式。
     * @param light 光照值。
     * @param color ARGB 顏色，與貼圖相乘。
     * @param matrices 目前的座標轉換。
     */
    fun modelPart(part: ModelPart, layer: WorldLayer, light: Int, color: Int, matrices: PoseStack) = part.render(matrices, consumers.getBuffer(layer), light, OverlayTexture.NO_OVERLAY, color)

    /**
     * 以原版的繪製器畫出實體。
     *
     * @param entity 實體。
     * @param x 水平位置。
     * @param y 垂直位置。
     * @param z 水平位置。
     * @param yaw 朝向。
     * @param light 光照值。
     * @param matrices 目前的座標轉換。
     */
    fun entity(entity: Entity, x: Double, y: Double, z: Double, yaw: Float, light: Int, matrices: PoseStack) = Minecraft.getInstance().entityRenderDispatcher.render(entity, x, y, z, yaw, 1f, matrices, consumers, light)

    /**
     * 畫出沒有陰影的文字。
     *
     * @param text 文字。
     * @param x 左側位置。
     * @param y 上側位置。
     * @param color ARGB 顏色。
     * @param matrices 目前的座標轉換。
     */
    fun text(text: Component, x: Float, y: Float, color: Int, matrices: PoseStack) {
        Minecraft.getInstance().font.drawInBatch(text, x, y, color, false, matrices.last().pose(), consumers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT)
    }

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
    fun outlinedText(text: Component, x: Float, y: Float, color: Int, outlineColor: Int, light: Int, matrices: PoseStack) {
        Minecraft.getInstance().font.drawInBatch8xOutline(text.visualOrderText, x, y, color, outlineColor, matrices.last().pose(), consumers, light)
    }

    /** 之後的圖形與模型疊上附魔光暈的環境。 */
    fun withGlint(): WorldCanvas = WorldCanvas { layer -> ItemRenderer.getFoilBufferDirect(consumers, layer, false, true) }

    /** 之後的圖形與模型只畫出附魔光暈、不畫出本身的環境。 */
    fun glintOnly(): WorldCanvas = WorldCanvas { _ -> consumers.getBuffer(RenderType.entityGlintDirect()) }

    /**
     * 之後的內容改變亮度與不透明度的環境。
     *
     * @param brightness 亮度，0 到 1。
     * @param opacity 不透明度，0 到 1。繪製方式必須支援半透明。
     */
    fun scaled(brightness: Float = 1f, opacity: Float = 1f): WorldCanvas = WorldCanvas { layer -> ColorScalingVertexConsumer(delegate = consumers.getBuffer(layer), brightness = brightness, opacity = opacity) }
}
