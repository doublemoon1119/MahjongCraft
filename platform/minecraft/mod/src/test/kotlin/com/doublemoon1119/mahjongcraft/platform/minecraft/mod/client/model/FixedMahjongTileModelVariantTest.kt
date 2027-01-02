package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 驗證固定牌模型的變體由模型載入以 synthetic ID 提供。 */
class FixedMahjongTileModelVariantTest {
    /** 模型載入只接管本次準備的 synthetic ID，其他模型交回原本的載入流程。 */
    @Test
    fun `model loading resolves only prepared synthetic ids`() {
        val variant = variant()
        val data = FixedMahjongTileModelPreparedData(variants = listOf(variant), effectiveAppearances = emptyMap())

        assertNotNull(MahjongTileModelLoadingPlugin.resolveModel(data, variant.modelId))
        assertNull(MahjongTileModelLoadingPlugin.resolveModel(data, resourceId("example", "item/other")))
    }

    /** 可見與未知牌 synthetic ID 不會因為 asset key 剛好叫 unknown 而互相覆蓋。 */
    @Test
    fun `synthetic ids separate visible and unknown variants`() {
        val visible = FixedMahjongTileModelPreparedData.syntheticModelId("example:tiles", "unknown")
        val unknown = FixedMahjongTileModelPreparedData.syntheticUnknownModelId("example:tiles")

        assertNotEquals(visible, unknown)
        assertEquals("example", visible.namespace)
        assertEquals("example", unknown.namespace)
    }

    /** 建立使用第三方 namespace 的固定牌模型變體測試資料。 */
    private fun variant(): FixedMahjongTileModelVariant = FixedMahjongTileModelVariant(
        modelId = resourceId("example", "mahjong_tile/variant/demo"),
        templateModelId = resourceId("mahjongcraft", "item/mahjong_tile_base"),
        frontTextureId = resourceId("example", "textures/item/mahjong_tile/inverted_five_pin.png"),
        coverTextureId = resourceId("example", "textures/item/mahjong_tile/example_cover.png"),
    )
}
