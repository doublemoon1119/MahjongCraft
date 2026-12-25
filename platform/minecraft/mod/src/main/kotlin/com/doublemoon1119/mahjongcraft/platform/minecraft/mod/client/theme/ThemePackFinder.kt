package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.google.gson.JsonObject
import net.minecraft.server.packs.metadata.MetadataSectionSerializer
import net.minecraft.server.packs.repository.Pack
import java.io.IOException

/**
 * 從遊戲的資源包清單找出主題。有主題標記的資源包都算，不論是模組附帶、玩家安裝或其他模組提供。
 *
 * - 標記寫在 `pack.mcmeta`，內容是空的物件：`"mahjongcraft_theme": {}`。這是資源包作者使用的公開格式，名稱與意思不能改變，不認得的欄位略過。
 * - 主題可以只更換一部分外觀，沒有提供的部分維持原樣。
 * - 資源包無法讀取時不列為主題，並記錄警告。同一個資源包的同一個原因只記錄一次。
 */
class ThemePackFinder {
    /** 記錄無法讀取的資源包。 */
    private val logger = mahjongCraftLogger(ThemePackFinder::class)

    /** 已經記錄過的警告，內容是資源包識別碼與原因。 */
    private val reported = mutableSetOf<Pair<String, String?>>()

    /**
     * 找出主題。
     *
     * @param packs 資源包清單。
     * @return 主題，順序與清單相同。
     */
    fun find(packs: Iterable<Pack>): List<ThemePack> = packs.filter(::isTheme).map { pack ->
        ThemePack(
            id = pack.id,
            title = pack.title,
            incompatibility = pack.compatibility.takeUnless { it.isCompatible }?.description,
        )
    }

    /**
     * 資源包是否有主題標記。標記不是物件時，遊戲會記錄錯誤並視為沒有標記。
     *
     * @param pack 資源包。
     * @return 有標記時為 true。
     */
    private fun isTheme(pack: Pack): Boolean = try {
        pack.open().use { it.getMetadataSection(ThemeSection) != null }
    } catch (exception: IOException) {
        if (reported.add(pack.id to exception.message)) logger.warn("Resource pack {} is not listed as a theme: {}", pack.id, exception.message)
        false
    }

    /** `pack.mcmeta` 中的主題標記。 */
    private object ThemeSection : MetadataSectionSerializer<Unit> {
        override fun getMetadataSectionName(): String = "mahjongcraft_theme"

        override fun fromJson(json: JsonObject) = Unit
    }
}
