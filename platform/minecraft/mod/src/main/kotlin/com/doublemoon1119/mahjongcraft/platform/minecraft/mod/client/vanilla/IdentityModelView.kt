package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import org.joml.Matrix4f

/**
 * 把繪製狀態的模型檢視矩陣設為單位矩陣來繪製，結束後還原。用於座標轉換已經包含鏡頭轉向的繪製。
 *
 * @param draw 繪製的內容。要在返回之前把緩衝畫出去。
 */
internal inline fun withIdentityModelView(draw: () -> Unit) {
    ModelViewMatrix.push()
    ModelViewMatrix.setIdentity()
    ModelViewMatrix.apply()
    try {
        draw()
    } finally {
        ModelViewMatrix.pop()
        ModelViewMatrix.apply()
    }
}

/**
 * 把繪製狀態的模型檢視矩陣換成指定的矩陣來繪製，結束後還原。
 *
 * @param matrix 模型檢視矩陣。
 * @param draw 繪製的內容。要在返回之前把緩衝畫出去。
 */
internal inline fun withModelView(matrix: Matrix4f, draw: () -> Unit) {
    ModelViewMatrix.push()
    ModelViewMatrix.setIdentity()
    ModelViewMatrix.multiply(matrix)
    ModelViewMatrix.apply()
    try {
        draw()
    } finally {
        ModelViewMatrix.pop()
        ModelViewMatrix.apply()
    }
}
