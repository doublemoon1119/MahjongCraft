package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.Resource

/** 主題預覽中，暫時代替遊戲圖片的物品、方塊與實體圖片。 */
internal interface PreviewModelTextures {
    /**
     * 加入預覽圖片。先前加入的圖片保留。圖片損壞時略過並記錄日誌。
     *
     * @param images 圖片檔案的位置與內容。
     */
    fun add(images: Map<ResourceLocation, Resource>)

    /**
     * 以預覽圖片執行一段繪製，結束後恢復遊戲的圖片。繪製的內容必須在結束前全部送出。
     *
     * @param draw 要執行的繪製。
     */
    fun draw(draw: () -> Unit)

    /** 釋放全部預覽圖片。 */
    fun release()
}
