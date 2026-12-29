package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSource

/**
 * 已截取的模型頭像，關閉時只釋放圖片資源。
 *
 * @property portrait 小頭像的圖片。
 * @property dispose 圖片擁有者提供的釋放操作。
 */
internal class CharacterPreviewImage(
    val portrait: PlayerPortraitSource.TextureRegion,
    private val dispose: () -> Unit,
) : AutoCloseable {
    /** 防止多個清理入口重複釋放貼圖。 */
    private var closed = false

    override fun close() {
        if (!closed) {
            closed = true
            dispose()
        }
    }
}
