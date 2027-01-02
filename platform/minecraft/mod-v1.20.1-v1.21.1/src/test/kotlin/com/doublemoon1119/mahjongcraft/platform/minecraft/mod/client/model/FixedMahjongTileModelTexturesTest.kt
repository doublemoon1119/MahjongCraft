package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.client.renderer.block.model.BlockModel
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證固定牌模型的變體覆寫材質，並保留模板。 */
class FixedMahjongTileModelTexturesTest {
    /** 變體覆寫正面、牌體與粒子材質，但仍以模板提供 parent 與 display。 */
    @Test
    fun `variant overrides tile textures while preserving template parent`() {
        val variant = variant()
        val model = variant.toUnbakedModel() as BlockModel

        assertEquals(variant.modelId.toString(), model.name)
        assertEquals(setOf(variant.templateModelId), model.dependencies.toSet())
        assertEquals(
            expected = resourceId("example", "item/mahjong_tile/inverted_five_pin"),
            actual = model.getMaterial("0").texture(),
        )
        assertEquals(
            expected = resourceId("example", "item/mahjong_tile/example_cover"),
            actual = model.getMaterial("1").texture(),
        )
        assertEquals(
            expected = resourceId("example", "item/mahjong_tile/example_cover"),
            actual = model.getMaterial("particle").texture(),
        )

        val template = BlockModel.fromString(
            """
            {
              "display": {"gui": {"rotation": [15, 150, 0], "scale": [0.7, 0.7, 0.7]}}
            }
            """.trimIndent(),
        )
        model.resolveParents { id -> if (id == variant.templateModelId) template else null }
        assertEquals(template.transforms.gui, model.transforms.gui)
    }

    /** 建立使用第三方 namespace 的固定牌模型變體測試資料。 */
    private fun variant(): FixedMahjongTileModelVariant = FixedMahjongTileModelVariant(
        modelId = resourceId("example", "mahjong_tile/variant/demo"),
        templateModelId = resourceId("mahjongcraft", "item/mahjong_tile_base"),
        frontTextureId = resourceId("example", "textures/item/mahjong_tile/inverted_five_pin.png"),
        coverTextureId = resourceId("example", "textures/item/mahjong_tile/example_cover.png"),
    )
}
