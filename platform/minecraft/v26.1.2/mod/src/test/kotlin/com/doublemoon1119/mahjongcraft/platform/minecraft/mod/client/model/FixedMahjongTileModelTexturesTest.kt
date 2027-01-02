package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.client.resources.model.sprite.TextureSlots
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證固定牌模型的變體覆寫材質，並保留模板。 */
class FixedMahjongTileModelTexturesTest {
    /** 變體覆寫正面、牌體與粒子材質，但仍以模板提供 parent 與 display。 */
    @Test
    fun `variant overrides tile textures while preserving template parent`() {
        val variant = variant()
        val model = variant.toUnbakedModel()

        assertEquals(variant.templateModelId, model.parent())
        assertNull(model.transforms(), "The template provides the display settings")
        val textures = TextureSlots.Resolver().addLast(model.textureSlots()).resolve { variant.modelId.toString() }
        assertEquals(
            expected = resourceId("example", "item/mahjong_tile/inverted_five_pin"),
            actual = textures.getMaterial("0")?.sprite(),
        )
        assertEquals(
            expected = resourceId("example", "item/mahjong_tile/example_cover"),
            actual = textures.getMaterial("1")?.sprite(),
        )
        assertEquals(
            expected = resourceId("example", "item/mahjong_tile/example_cover"),
            actual = textures.getMaterial("particle")?.sprite(),
        )
    }

    /** 建立使用第三方 namespace 的固定牌模型變體測試資料。 */
    private fun variant(): FixedMahjongTileModelVariant = FixedMahjongTileModelVariant(
        modelId = resourceId("example", "mahjong_tile/variant/demo"),
        templateModelId = resourceId("mahjongcraft", "item/mahjong_tile_base"),
        frontTextureId = resourceId("example", "textures/item/mahjong_tile/inverted_five_pin.png"),
        coverTextureId = resourceId("example", "textures/item/mahjong_tile/example_cover.png"),
    )
}
