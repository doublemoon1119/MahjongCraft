package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceProvider

/**
 * 尚未套用的主題在預覽中使用的物品、方塊與實體圖片。
 *
 * - 模型沿用遊戲已經載入的，所以主題更換了模型或方塊狀態的東西，要套用後才看得到。
 * - 每次只準備一頁用到的圖片，換主題或離開畫面時釋放。
 *
 * @property switcher 讀取選用主題後的資源。
 * @property current 遊戲目前使用的資源。
 * @property textures 代替遊戲的圖片。
 */
internal class ThemePreviewModels(
    private val switcher: ThemeSwitcher,
    private val current: () -> ResourceProvider,
    private val textures: PreviewModelTextures,
) {
    /** 所選的主題。null 表示預設外觀。 */
    private var themeId: String? = null

    /** 所選的就是目前的主題，直接使用遊戲的圖片。 */
    private var isActive = true

    /** 已經處理過、畫在模型上的圖片檔案。 */
    private val preparedModelImages = mutableSetOf<Identifier>()

    /** 已經處理過、直接畫出的圖片檔案。 */
    private val preparedImages = mutableSetOf<Identifier>()

    /**
     * 改變所選的主題，並釋放之前的圖片。
     *
     * @param themeId 所選的主題。null 表示預設外觀。
     * @param activeId 目前的主題。null 表示預設外觀。
     */
    fun choose(themeId: String?, activeId: String?) {
        release()
        this.themeId = themeId
        isActive = themeId == activeId
    }

    /**
     * 準備一頁用到的圖片。會讀取資源包，只在換主題或換頁時呼叫。
     *
     * @param content 這一頁用到的模型與圖片。
     * @return 這一頁用到的檔案，以及套用前能不能看到。
     */
    fun prepare(content: ThemePreviewContent): ThemePreviewModelState {
        val now = current()
        val before = ModelAssetReader(now).read(content.definitions)
        val direct = content.textures + content.images + content.backgrounds
        if (isActive) return ThemePreviewModelState(files = before.files + direct, isVisible = true)
        return switcher.readWith(themeId) { chosen ->
            val after = ModelAssetReader(chosen).read(content.definitions)
            val files = before.files + after.files + direct
            if (after.definitions != before.definitions) return@readWith ThemePreviewModelState(files = files, isVisible = false)
            textures.add(
                modelImages = changedImages(files = (after.textures + content.textures).filter(preparedModelImages::add), now = now, chosen = chosen),
                images = changedImages(files = content.images.filter(preparedImages::add), now = now, chosen = chosen),
            )
            ThemePreviewModelState(files = files, isVisible = true)
        }
    }

    /**
     * 以預覽的圖片執行一段繪製。
     *
     * @param draw 要執行的繪製。
     */
    fun draw(draw: () -> Unit) = textures.draw(draw)

    /** 釋放全部預覽圖片，改回遊戲的圖片。 */
    fun release() {
        preparedModelImages.clear()
        preparedImages.clear()
        textures.release()
    }

    /**
     * 找出套用後會不同的圖片。
     *
     * @param files 圖片檔案。
     * @param now 遊戲目前使用的資源。
     * @param chosen 選用主題後的資源。
     * @return 圖片檔案與新的內容。
     */
    private fun changedImages(files: Collection<Identifier>, now: ResourceProvider, chosen: ResourceProvider): Map<Identifier, Resource> = buildMap {
        files.forEach { file ->
            val image = chosen.getResource(file).orElse(null) ?: return@forEach
            if (image.sourcePackId() != now.getResource(file).orElse(null)?.sourcePackId()) put(file, image)
        }
    }
}
