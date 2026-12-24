package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.testPackResources
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證清單中的資源包與已經打開的內容如何對應。 */
class OpenedPacksTest {
    /** 原版資源包的內容。 */
    private val vanilla = testPackResources("vanilla", Path.of(""))

    /** 內容的識別碼與清單不同的模組資源包。 */
    private val mod = testPackResources("foo-1.0.jar", Path.of(""))

    /** 內容的識別碼與清單不同時，依順序對應。 */
    @Test
    fun `matches packs by position when their own ids differ`() {
        assertEquals(mapOf("vanilla" to vanilla, "mod:foo" to mod), OpenedPacks.byId(listOf("vanilla", "mod:foo"), listOf(vanilla, mod)))
    }

    /** 清單變動過時只列出識別碼相同的資源包，不把內容對應到錯誤的資源包。 */
    @Test
    fun `matches packs by id after the list has changed`() {
        assertEquals(mapOf("vanilla" to vanilla), OpenedPacks.byId(listOf("vanilla"), listOf(mod, vanilla)))
    }
}
