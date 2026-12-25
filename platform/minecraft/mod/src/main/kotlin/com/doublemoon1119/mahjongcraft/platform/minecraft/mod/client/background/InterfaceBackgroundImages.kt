package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.SelectedBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId

/** 目前資源包提供的介面底圖。每次用戶端資源重新載入時整份換新。 */
internal object InterfaceBackgroundImages {
    /** 目前可以使用的底圖。由資源載入流程整份換新，繪製時讀取。 */
    @Volatile
    private var images: Map<InterfaceBackground, BackgroundImage> = emptyMap()

    /** [drawWith] 進行中時代替 [images] 的底圖。只在繪製執行緒使用。 */
    private var substitute: Map<InterfaceBackground, BackgroundImage>? = null

    /**
     * 登記資源重新載入時的讀取。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        val loader = BackgroundImageLoader()
        events.onClientResourceReload(resourceId("mahjongcraft", "interface_backgrounds")) { images = loader.load(it) }
    }

    /**
     * 選出一個背景要用的底圖。
     *
     * @param background 要繪製的背景。
     * @return 選出的底圖。資源包沒有提供時為 null，呼叫端以自己的顏色繪製。
     */
    fun select(background: InterfaceBackground): SelectedBackground<BackgroundImage>? = background.select(substitute ?: images)

    /**
     * 執行一段繪製，期間全部介面背景改用指定的底圖，結束後恢復。
     *
     * @param images 暫時使用的底圖。沒有列出的背景視為沒有提供。
     * @param draw 要執行的繪製。
     */
    fun drawWith(images: Map<InterfaceBackground, BackgroundImage>, draw: () -> Unit) {
        val outer = substitute
        substitute = images
        try {
            draw()
        } finally {
            substitute = outer
        }
    }
}
