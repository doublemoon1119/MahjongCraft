package com.doublemoon1119.mahjongcraft.platform.minecraft.player

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
/** 驗證公開 indicator 顯示 registry 的 namespaced ID 與凍結契約。 */
class PublicPlayerIndicatorDisplayRegistryTest {
    /** 可查回已登記顯示，且 freeze 後禁止新登記。 */
    @Test
    fun `registers and freezes displays`() {
        val registry = PublicPlayerIndicatorDisplayRegistryImpl()
        val display = PublicPlayerIndicatorDisplay("test.indicator", 0x123456)
        registry.register(PublicPlayerIndicatorDisplayDefinition("test:indicator", display))
        assertEquals(display, registry.find("test:indicator"))
        registry.freeze()
        assertFailsWith<IllegalStateException> {
            registry.register(PublicPlayerIndicatorDisplayDefinition("test:late", display))
        }
    }

    /** 非 namespaced 與重複 ID 均應拒絕。 */
    @Test
    fun `rejects invalid IDs and duplicate displays`() {
        val registry = PublicPlayerIndicatorDisplayRegistryImpl()
        val display = PublicPlayerIndicatorDisplay("test.indicator")
        assertFailsWith<IllegalArgumentException> { registry.register(PublicPlayerIndicatorDisplayDefinition("indicator", display)) }
        registry.register(PublicPlayerIndicatorDisplayDefinition("test:indicator", display))
        assertFailsWith<IllegalArgumentException> { registry.register(PublicPlayerIndicatorDisplayDefinition("test:indicator", display)) }
    }
}
