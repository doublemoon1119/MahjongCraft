package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.ProjectionType
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenPosition
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.state.gui.BlitRenderState
import net.minecraft.util.ARGB
import net.minecraft.util.LightCoordsUtil
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3f
import org.joml.Matrix3x2f
import org.joml.Matrix4f
import org.joml.Vector3f

/** 鏡頭看得到的最近距離，以格為單位。 */
private const val NEAR_DISTANCE = 0.05f

/** 鏡頭看得到的最遠距離，以格為單位。 */
private const val FAR_DISTANCE = 64f

/** 沒有遠近感的場景往前與往後各看得到多遠，以畫面座標計。 */
private const val FLAT_DEPTH = 10000f

/** 物品圖示的邊長。 */
private const val ICON_SIZE = 16f

/** 物品圖示的中心與左上角的距離。 */
private const val ICON_CENTER = ICON_SIZE / 2

/**
 * 以畫面座標為基礎的立體座標轉換，已套用目前的平移與縮放。改變它不影響之後的平面內容。
 *
 * @return 新的座標轉換。
 */
internal fun GuiCanvas.worldMatrices(): PoseStack {
    val current = graphics.pose()
    return PoseStack().apply {
        last().pose().set(
            Matrix4f()
                .m00(current.m00()).m01(current.m01())
                .m10(current.m10()).m11(current.m11())
                .m30(current.m20()).m31(current.m21()),
        )
        // 介面只平移、縮放與平面旋轉。除去縮放後法線維持單位長度，明暗不隨介面大小改變。
        last().normal().set(last().pose()).normalizeColumns()
    }
}

/**
 * 以 [WorldCanvas] 畫出平面內容，與其他平面內容依呼叫的先後疊放。只支援貼圖與文字。
 *
 * @param draw 以畫面座標的座標轉換畫出內容。
 */
internal fun GuiCanvas.embedded(draw: (PoseStack, WorldCanvas) -> Unit) = draw(worldMatrices(), WorldCanvas(FlatWorldSink(this)))

/**
 * 在平面內容之間畫出立體物件，光從正面照來。
 *
 * @param draw 以畫面座標的座標轉換畫出物件。
 */
internal fun GuiCanvas.frontLit(draw: (PoseStack, WorldCanvas) -> Unit) {
    val matrices = worldMatrices()
    drawFlatScene(area = ScreenRectangle(0, 0, guiWidth(), guiHeight()), light = SceneLight.FLAT_ITEMS) { draw(matrices, it) }
}

/**
 * 以畫面座標畫出沒有遠近感的立體場景，光從鏡頭前上方照來。
 *
 * 場景不被先前的介面擋住，之後繪製的介面也能蓋在場景上。[draw] 不一定在這個方法返回之前執行。
 *
 * @param clip 只畫出這塊範圍內的部分。
 * @param draw 畫出場景。
 */
internal fun GuiCanvas.scene(clip: ScreenRectangle, draw: (BatchedWorldCanvas) -> Unit) = drawFlatScene(area = clip, light = SceneLight.CAMERA, draw = draw)

/**
 * 以有遠近感的鏡頭畫出立體場景，光從鏡頭前上方照來。
 *
 * - 座標的原點在鏡頭，X 往右、Y 往上、Z 往鏡頭後方。
 * - 場景不被先前的介面擋住，之後繪製的介面也能蓋在場景上。[draw] 不一定在這個方法返回之前執行。
 *
 * @param area 場景畫在畫面的哪個範圍，超出範圍的部分不會裁掉。
 * @param fovDegrees 鏡頭的垂直視野。
 * @param draw 畫出場景。
 */
internal fun GuiCanvas.cameraScene(area: ScreenRectangle, fovDegrees: Double, draw: (BatchedWorldCanvas) -> Unit) {
    val window = Minecraft.getInstance().window
    val screenAspect = window.width.coerceAtLeast(1).toFloat() / window.height.coerceAtLeast(1)
    val widthShare = area.width().toFloat() / guiWidth()
    val heightShare = area.height().toFloat() / guiHeight()
    // 先把整個畫面縮小並移到指定的範圍，再套用鏡頭的遠近感。
    val placement = Matrix4f()
        .translation((area.left() + area.right()).toFloat() / guiWidth() - 1f, 1f - (area.top() + area.bottom()).toFloat() / guiHeight(), 0f)
        .scale(widthShare, heightShare, 1f)
    val perspective = Matrix4f().setPerspective(
        Math.toRadians(fovDegrees).toFloat(),
        screenAspect * widthShare / heightShare,
        NEAR_DISTANCE,
        FAR_DISTANCE,
        RenderSystem.getDevice().isZZeroToOne,
    )
    drawScene(
        area = ScreenRectangle(0, 0, guiWidth(), guiHeight()),
        projection = placement.mul(perspective),
        type = ProjectionType.PERSPECTIVE,
        light = SceneLight.CAMERA,
        draw = draw,
    )
}

/**
 * 畫出沒有遠近感、使用畫面座標的場景。
 *
 * @param area 只畫出這塊範圍內的部分。
 * @param light 場景的光。
 * @param draw 畫出場景。
 */
internal fun GuiCanvas.drawFlatScene(area: ScreenRectangle, light: SceneLight, draw: (BatchedWorldCanvas) -> Unit) = drawScene(
    area = area,
    projection = Matrix4f().setOrtho(
        area.left().toFloat(),
        area.right().toFloat(),
        area.bottom().toFloat(),
        area.top().toFloat(),
        -FLAT_DEPTH,
        FLAT_DEPTH,
        RenderSystem.getDevice().isZZeroToOne,
    ),
    type = ProjectionType.ORTHOGRAPHIC,
    light = light,
    draw = draw,
)

/**
 * 以目前的圖片畫出物品圖示，每個圖示邊長 16 像素。
 *
 * 原版會保留畫過的圖示重複使用，暫時代替的圖片因此不會反映在一般的圖示上。這裡每次都重新繪製，順序與光照與原版的圖示相同。
 *
 * @param icons 物品與圖示左上角的位置。
 */
internal fun GuiCanvas.currentItemIcons(icons: List<Pair<ItemStack, ScreenPosition>>) {
    val level = Minecraft.getInstance().level
    val byLight = icons.groupBy { (stack, _) ->
        val state = ItemStackRenderState()
        Minecraft.getInstance().itemModelResolver.updateForTopItem(state, stack, ItemDisplayContext.GUI, level, null, 0)
        if (state.usesBlockLight()) SceneLight.BLOCK_ITEMS else SceneLight.FLAT_ITEMS
    }
    val matrices = worldMatrices()
    byLight.forEach { (light, sameLight) ->
        drawFlatScene(area = ScreenRectangle(0, 0, guiWidth(), guiHeight()), light = light) { canvas ->
            sameLight.forEach { (stack, position) ->
                matrices.pushPose()
                matrices.translate(position.x + ICON_CENTER, position.y + ICON_CENTER, 0f)
                matrices.scale(ICON_SIZE, -ICON_SIZE, ICON_SIZE)
                canvas.item(stack, ItemDisplayContext.GUI, LightCoordsUtil.FULL_BRIGHT, matrices, level, 0)
                matrices.popPose()
            }
        }
    }
}

/**
 * 先把場景畫成透明底的圖片，再把圖片當成平面內容放進介面。
 *
 * @param area 圖片在畫面上的範圍。
 * @param projection 把場景對應到圖片的投影矩陣。
 * @param type 投影的種類。
 * @param light 場景的光。
 * @param draw 畫出場景。
 */
private fun GuiCanvas.drawScene(area: ScreenRectangle, projection: Matrix4f, type: ProjectionType, light: SceneLight, draw: (BatchedWorldCanvas) -> Unit) {
    val scale = Minecraft.getInstance().window.guiScale
    val width = area.width() * scale
    val height = area.height() * scale
    if (width <= 0 || height <= 0) return
    val target = SceneTargetPool.acquire(width, height)
    SceneRendering.draw(target = target, projection = projection, type = type, light = light, draw = draw)
    graphics.guiRenderState.addGuiElement(
        BlitRenderState(
            RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
            TextureSetup.singleTexture(target.colorView, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
            Matrix3x2f(),
            area.left(),
            area.top(),
            area.right(),
            area.bottom(),
            0f,
            1f,
            1f,
            0f,
            premultiplied(applyTint(-1)),
            graphics.scissorStack.peek(),
        ),
    )
}

/**
 * 把顏色先乘上自己的不透明度，配合已經乘過不透明度的場景圖片。
 *
 * @param color ARGB 顏色。
 * @return 乘過不透明度的 ARGB 顏色。
 */
private fun premultiplied(color: Int): Int = ARGB.alpha(color).let { ARGB.multiply(color, ARGB.color(255, it, it, it)) }

/** 把每一欄縮放成單位長度。 */
private fun Matrix3f.normalizeColumns() {
    for (index in 0..2) setColumn(index, getColumn(index, Vector3f()).normalize())
}
