package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.imageTexture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import java.io.InputStream

/** 登記與釋放主題預覽的貼圖。 */
internal interface PreviewTextures {
    /**
     * 讀取圖片並登記成貼圖。
     *
     * @param background 圖片所屬的介面背景。
     * @param stream 圖片內容。
     * @return 貼圖的識別碼。
     * @throws java.io.IOException 圖片無法讀取。
     */
    fun register(background: InterfaceBackground, stream: InputStream): Identifier

    /**
     * 釋放登記過的貼圖。
     *
     * @param texture 貼圖的識別碼。
     */
    fun release(texture: Identifier)

    /** 把貼圖登記在遊戲中。每種介面背景固定使用同一個識別碼。 */
    object Game : PreviewTextures {
        override fun register(background: InterfaceBackground, stream: InputStream): Identifier {
            val texture = imageTexture("MahjongCraft theme preview ${background.fileName}", NativeImage.read(stream))
            return id(background).also { Minecraft.getInstance().textureManager.register(it, texture) }
        }

        override fun release(texture: Identifier) = Minecraft.getInstance().textureManager.release(texture)

        /**
         * 預覽貼圖的識別碼。
         *
         * @param background 介面背景。
         * @return 與資源包中的底圖不同的識別碼。
         */
        fun id(background: InterfaceBackground): Identifier = resourceId("mahjongcraft", "theme_preview/${background.fileName}")
    }
}
