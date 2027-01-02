package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ModelViewMatrix
import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexSorting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenPosition
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.opengl.GL11

/** 方向光左右偏開的分量。 */
private const val SIDE_LIGHT = 0.2f

/** 方向光從上方照來的分量。 */
private const val UP_LIGHT = 0.6f

/** 方向光從鏡頭照向場景的分量。 */
private const val FRONT_LIGHT = 1f

/** 鏡頭看得到的最近距離，以格為單位。 */
private const val NEAR_DISTANCE = 0.05f

/** 鏡頭看得到的最遠距離，以格為單位。 */
private const val FAR_DISTANCE = 64f

/**
 * 以畫面座標為基礎的立體座標轉換，已套用目前的平移與縮放。改變它不影響之後的平面內容。
 *
 * @return 新的座標轉換。
 */
internal fun GuiCanvas.worldMatrices(): PoseStack {
    val current = graphics.pose().last()
    return PoseStack().apply {
        last().pose().set(current.pose())
        // 介面只平移、縮放與平面旋轉。除去縮放後法線維持單位長度，明暗不隨介面大小改變。
        last().normal().set(Matrix3f(current.normal()).normalizeColumns())
    }
}

/**
 * 以 [WorldCanvas] 畫出平面內容，與其他平面內容依呼叫的先後疊放。
 *
 * @param draw 以畫面座標的座標轉換畫出內容。
 */
internal fun GuiCanvas.embedded(draw: (PoseStack, WorldCanvas) -> Unit) {
    val matrices = graphics.pose()
    matrices.pushPose()
    try {
        draw(matrices, WorldCanvas(graphics.bufferSource()))
    } finally {
        matrices.popPose()
        graphics.flush()
    }
}

/**
 * 在平面內容之間畫出立體物件，光從正面照來。
 *
 * @param draw 以畫面座標的座標轉換畫出物件。
 */
internal fun GuiCanvas.frontLit(draw: (PoseStack, WorldCanvas) -> Unit) {
    Lighting.setupForFlatItems()
    try {
        embedded(draw)
    } finally {
        Lighting.setupFor3DItems()
    }
}

/**
 * 以畫面座標畫出沒有遠近感的立體場景，光從鏡頭前上方照來。
 *
 * 場景不被先前的介面擋住，之後繪製的介面也能蓋在場景上。[draw] 不一定在這個方法返回之前執行。
 *
 * @param clip 只畫出這塊範圍內的部分。
 * @param draw 畫出場景。
 */
internal fun GuiCanvas.scene(clip: ScreenRectangle, draw: (BatchedWorldCanvas) -> Unit) {
    graphics.flush()
    clearDepth()
    enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom())
    try {
        drawLit(draw)
    } finally {
        disableScissor()
        Lighting.setupFor3DItems()
        clearDepth()
    }
}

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
    val projection = Matrix4f(RenderSystem.getProjectionMatrix())
    val sorting = RenderSystem.getVertexSorting()
    val window = Minecraft.getInstance().window
    val screenAspect = window.width.coerceAtLeast(1).toFloat() / window.height.coerceAtLeast(1)
    val widthShare = area.width().toFloat() / guiWidth()
    val heightShare = area.height().toFloat() / guiHeight()
    // 先把整個畫面縮小並移到指定的範圍，再套用鏡頭的遠近感。
    val placement = Matrix4f()
        .translation((area.left() + area.right()).toFloat() / guiWidth() - 1f, 1f - (area.top() + area.bottom()).toFloat() / guiHeight(), 0f)
        .scale(widthShare, heightShare, 1f)
    graphics.flush()
    clearDepth()
    ModelViewMatrix.push()
    try {
        ModelViewMatrix.setIdentity()
        ModelViewMatrix.apply()
        RenderSystem.setProjectionMatrix(
            placement.mul(Matrix4f().setPerspective(Math.toRadians(fovDegrees).toFloat(), screenAspect * widthShare / heightShare, NEAR_DISTANCE, FAR_DISTANCE)),
            VertexSorting.DISTANCE_TO_ORIGIN,
        )
        drawLit(draw)
    } finally {
        ModelViewMatrix.pop()
        ModelViewMatrix.apply()
        RenderSystem.setProjectionMatrix(projection, sorting)
        Lighting.setupFor3DItems()
        clearDepth()
    }
}

/**
 * 設好場景的光照後畫出場景，並送出全部內容。
 *
 * @param draw 畫出場景。
 */
private fun drawLit(draw: (BatchedWorldCanvas) -> Unit) {
    RenderSystem.setShaderLights(
        Vector3f(-SIDE_LIGHT, UP_LIGHT, FRONT_LIGHT).normalize(),
        Vector3f(SIDE_LIGHT, UP_LIGHT, FRONT_LIGHT).normalize(),
    )
    RenderSystem.enableDepthTest()
    val canvas = BatchedWorldCanvas.shared()
    try {
        draw(canvas)
    } finally {
        canvas.flush()
    }
}

/** 把每一欄縮放成單位長度。 */
private fun Matrix3f.normalizeColumns(): Matrix3f = apply {
    for (index in 0..2) setColumn(index, getColumn(index, Vector3f()).normalize())
}

/** 清除畫面的深度，之後的內容不被先前的擋住。 */
private fun clearDepth() = RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)

/**
 * 以目前的圖片畫出物品圖示，每個圖示邊長 16 像素。
 *
 * 這個版本的物品圖示每次都重新繪製，與一般的圖示相同。
 *
 * @param icons 物品與圖示左上角的位置。
 */
internal fun GuiCanvas.currentItemIcons(icons: List<Pair<ItemStack, ScreenPosition>>) = icons.forEach { (stack, position) -> renderItem(stack, position.x, position.y) }
