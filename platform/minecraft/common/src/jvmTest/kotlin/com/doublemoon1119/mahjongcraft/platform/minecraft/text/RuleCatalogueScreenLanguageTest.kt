package com.doublemoon1119.mahjongcraft.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.catalogue.MinecraftRuleCatalogueScreenKeys
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue

/** 驗證規則一覽畫面使用的翻譯鍵在所有支援語系中都有非空翻譯。 */
class RuleCatalogueScreenLanguageTest {
    /** 支援的 Minecraft 語系代碼。 */
    private val locales = listOf("en_us", "ja_jp", "zh_cn", "zh_tw")

    /** 驗證每個語系都提供規則一覽畫面的完整翻譯鍵集合。 */
    @Test
    fun `all locales contain rule catalogue screen translations`() {
        locales.forEach { locale ->
            val translations = mergedJsonResource("assets/mahjongcraft/lang/$locale.json")

            MinecraftRuleCatalogueScreenKeys.ALL.forEach { key ->
                assertTrue(
                    actual = translations[key]?.jsonPrimitive?.content?.isNotBlank() == true,
                    message = "$locale is missing rule catalogue screen key: $key",
                )
            }
        }
    }
}
