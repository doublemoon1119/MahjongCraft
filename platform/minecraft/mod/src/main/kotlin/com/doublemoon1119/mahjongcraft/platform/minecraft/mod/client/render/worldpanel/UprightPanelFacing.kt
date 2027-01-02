package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.cameraFacingRotation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.cameraPosition
import net.minecraft.client.renderer.entity.EntityRenderDispatcher
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * 浮在桌上的資訊面板的轉向：面板永遠直立，只在水平方向轉向鏡頭所在的位置，例如結算、本局資訊與骰子結果面板。
 *
 * - 玩家原地轉頭、抬頭或低頭時面板不動；結算面板靠這一點讓準星在各行之間上下移動，選擇要看明細的一行。
 * - 玩家走動時面板轉過來面向玩家。
 * - 鏡頭在面板正上方或正下方、看不出水平方向時，改用一般的面向鏡頭轉向。
 * - 畫面中的場景（例如教學頁面）的面板固定在場景裡，由場景自己指定朝向鏡頭的方向。
 */
object UprightPanelFacing {
    /** 鏡頭與面板的水平距離小於這個值時視為正上方或正下方。 */
    private const val MIN_HORIZONTAL_DISTANCE_SQUARED = 1.0e-6f

    /**
     * 面板目前的轉向。
     *
     * @param dispatcher 提供鏡頭與一般面向鏡頭轉向的繪製器。
     * @param panelOrigin 面板原點的世界座標。
     * @return 新的轉向，取代面向鏡頭轉向使用。
     */
    fun rotation(dispatcher: EntityRenderDispatcher, panelOrigin: Vec3): Quaternionf {
        val toCamera = dispatcher.cameraPosition.subtract(panelOrigin)
        return rotation(dispatcher.cameraFacingRotation(), Vector3f(toCamera.x.toFloat(), toCamera.y.toFloat(), toCamera.z.toFloat()))
    }

    /**
     * 由一般的面向鏡頭轉向算出直立的轉向：保留面板正面與上方的朝向，只去掉前後的仰角。
     *
     * @param cameraFacing 一般的面向鏡頭轉向。
     * @param toCamera 從面板原點指向鏡頭的向量。改給面板固定的朝向時，畫出向著鏡頭的那一面。
     * @return 新的轉向。
     */
    fun rotation(cameraFacing: Quaternionf, toCamera: Vector3f): Quaternionf {
        val horizontal = Vector3f(toCamera.x, 0f, toCamera.z)
        if (horizontal.lengthSquared() < MIN_HORIZONTAL_DISTANCE_SQUARED) return Quaternionf(cameraFacing)
        horizontal.normalize()
        val facingZ = cameraFacing.transform(Vector3f(0f, 0f, 1f))
        val facingY = cameraFacing.transform(Vector3f(0f, 1f, 0f))
        val z = if (facingZ.dot(horizontal) >= 0f) horizontal else horizontal.negate(Vector3f())
        val y = Vector3f(0f, if (facingY.y >= 0f) 1f else -1f, 0f)
        val x = y.cross(z, Vector3f())
        return Quaternionf().setFromNormalized(Matrix3f(x, y, z))
    }
}
