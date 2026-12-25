package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.google.gson.JsonParseException
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection
import net.minecraft.server.packs.resources.Resource
import java.io.IOException

/**
 * 動畫圖片中的一格。
 *
 * @property x 左界。
 * @property y 上界。
 * @property width 寬度。
 * @property height 高度。
 */
internal data class PreviewFrame(val x: Int, val y: Int, val width: Int, val height: Int) {
    companion object {
        /**
         * 找出套用後先看到的一格，規則與遊戲相同。
         *
         * - 沒有動畫設定時為整張圖片。
         * - 設定列出兩格以上有效的順序時為第一格，否則為左上角的一格。
         *
         * @param resource 圖片檔案。
         * @param imageWidth 圖片的寬度。
         * @param imageHeight 圖片的高度。
         * @return 要顯示的一格。每格的大小不能整除圖片時為 null。
         * @throws IOException 動畫設定無法讀取，或內容有錯。
         */
        fun first(resource: Resource, imageWidth: Int, imageHeight: Int): PreviewFrame? {
            val animation = try {
                resource.metadata().getSection(AnimationMetadataSection.SERIALIZER).orElse(null)
            } catch (exception: JsonParseException) {
                throw IOException("The animation settings are invalid", exception)
            } catch (exception: IllegalArgumentException) {
                throw IOException("The animation settings are invalid", exception)
            } ?: return PreviewFrame(x = 0, y = 0, width = imageWidth, height = imageHeight)
            val size = animation.calculateFrameSize(imageWidth, imageHeight)
            val fits = size.width() in 1..imageWidth && size.height() in 1..imageHeight && imageWidth % size.width() == 0 && imageHeight % size.height() == 0
            if (!fits) return null
            val columns = imageWidth / size.width()
            val count = columns * (imageHeight / size.height())
            val order = buildList {
                animation.forEachFrame { index, ticks -> if (index in 0 until count && ticks > 0) add(index) }
            }
            val index = order.takeIf { it.size > 1 }?.first() ?: 0
            return PreviewFrame(x = index % columns * size.width(), y = index / columns * size.height(), width = size.width(), height = size.height())
        }
    }
}
