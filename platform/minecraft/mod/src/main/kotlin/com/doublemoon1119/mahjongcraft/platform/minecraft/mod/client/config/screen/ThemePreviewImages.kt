package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.BackgroundImage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.BackgroundImageLoader
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier

/**
 * 尚未套用的主題在預覽中使用的介面底圖。
 *
 * - 底圖依套用後的資源包順序選出，缺少或損壞時與實際套用一樣使用預設外觀。
 * - 圖片另外登記成預覽專用的貼圖，不影響其他畫面。換主題或離開畫面時釋放。
 * - 所選的就是目前的主題時不讀取圖片，直接使用目前的底圖。
 *
 * @property switcher 讀取選用主題後的資源。
 * @property textures 登記與釋放預覽貼圖。
 */
internal class ThemePreviewImages(
    private val switcher: ThemeSwitcher,
    private val textures: PreviewTextures,
) {
    /** 已登記、離開或換主題時要釋放的貼圖。 */
    private val registered = mutableListOf<Identifier>()

    /** 預覽使用的底圖。使用目前的底圖時為 null。 */
    private var images: Map<InterfaceBackground, BackgroundImage>? = null

    /**
     * 換成選用指定主題後的底圖。會讀取圖片，只在選擇改變時呼叫。中途失敗時釋放已經登記的貼圖。
     *
     * @param themeId 所選的主題。null 表示預設外觀。
     * @param activeId 目前的主題。null 表示預設外觀。
     */
    fun show(themeId: String?, activeId: String?) {
        release()
        if (themeId == activeId) return
        val loader = BackgroundImageLoader { background, stream -> textures.register(background, stream).also(registered::add) }
        try {
            images = switcher.readWith(themeId, loader::load)
        } finally {
            if (images == null) release()
        }
    }

    /**
     * 以預覽的底圖執行一段繪製。
     *
     * @param draw 要執行的繪製。
     */
    fun draw(draw: () -> Unit) {
        val shown = images
        if (shown == null) draw() else InterfaceBackgroundImages.drawWith(shown, draw)
    }

    /** 釋放全部預覽貼圖，改回目前的底圖。 */
    fun release() {
        images = null
        registered.forEach(textures::release)
        registered.clear()
    }
}
