package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.mojang.blaze3d.platform.NativeImage

/**
 * 取出圖片左上角的一塊並改變大小，不混合顏色。
 *
 * @param sourceWidth 取出的寬度。
 * @param sourceHeight 取出的高度。
 * @param width 結果的寬度。
 * @param height 結果的高度。
 * @return 新的圖片，由呼叫端關閉。原本的圖片不變。
 */
internal fun NativeImage.scaled(sourceWidth: Int = this.width, sourceHeight: Int = this.height, width: Int, height: Int): NativeImage {
    val result = NativeImage(width, height, false)
    for (y in 0 until height) {
        for (x in 0 until width) result.setPixelRGBA(x, y, getPixelRGBA(x * sourceWidth / width, y * sourceHeight / height))
    }
    return result
}
