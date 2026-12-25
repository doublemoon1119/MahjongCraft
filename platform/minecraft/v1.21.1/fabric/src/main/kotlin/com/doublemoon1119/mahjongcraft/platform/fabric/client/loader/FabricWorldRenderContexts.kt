package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext
import org.joml.Matrix4f

/** 把以鏡頭為原點的世界座標轉成鏡頭方向的座標轉換。這個版本由世界繪製的參數直接提供，畫實體之前還沒有實體使用的座標轉換。 */
internal val WorldRenderContext.cameraRotation: Matrix4f
    get() = positionMatrix()
