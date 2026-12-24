package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.ThemeMarkerParser
import com.google.gson.JsonObject
import net.minecraft.server.packs.metadata.MetadataSectionSerializer
import net.minecraft.server.packs.repository.Pack
import java.io.IOException

/**
 * 從遊戲的資源包清單找出主題。有主題標記的資源包都算，不論是模組附帶、玩家安裝或其他模組提供。
 *
 * 標記有錯或資源包無法讀取時不列為主題，並記錄警告。同一個資源包的同一個原因只記錄一次。
 */
class ThemePackFinder {
    /** 記錄無法使用的標記。 */
    private val logger = mahjongCraftLogger(ThemePackFinder::class)

    /** 已經記錄過的警告，內容是資源包識別碼與原因。 */
    private val reported = mutableSetOf<Pair<String, String?>>()

    /**
     * 找出主題。
     *
     * @param packs 資源包清單。
     * @return 主題，順序與清單相同。
     */
    fun find(packs: Iterable<Pack>): List<ThemePack> = packs.mapNotNull(::read)

    /**
     * 讀取一個資源包的標記。
     *
     * @param pack 資源包。
     * @return 主題。沒有標記或標記有錯時為 null。
     */
    private fun read(pack: Pack): ThemePack? = try {
        pack.open().use { it.getMetadataSection(ThemeSection) }?.let { marker ->
            ThemePack(id = pack.id, title = pack.title, category = ThemeMarkerParser.parse(marker))
        }
    } catch (exception: IOException) {
        ignore(pack, exception)
    } catch (exception: IllegalArgumentException) {
        ignore(pack, exception)
    }

    /**
     * 記錄標記的錯誤，不把這個資源包列為主題。
     *
     * @param pack 資源包。
     * @param cause 錯誤原因。
     * @return 固定為 null。
     */
    private fun ignore(pack: Pack, cause: Exception): ThemePack? {
        if (reported.add(pack.id to cause.message)) logger.warn("Resource pack {} is not listed as a theme: {}", pack.id, cause.message)
        return null
    }

    /** 取出 `pack.mcmeta` 中主題標記的 JSON 文字。 */
    private object ThemeSection : MetadataSectionSerializer<String> {
        override fun getMetadataSectionName(): String = ThemeMarkerParser.SECTION

        override fun fromJson(json: JsonObject): String = json.toString()
    }
}
