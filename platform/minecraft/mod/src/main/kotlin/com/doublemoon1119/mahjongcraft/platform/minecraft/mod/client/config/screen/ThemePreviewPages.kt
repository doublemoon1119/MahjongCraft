package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongStoolBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScenes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.ModItemTags
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.tags.TagKey
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block

/** 各個預覽分類的頁面。擴充的內容自動列出，排在內建之後。 */
internal object ThemePreviewPages {
    /** 觀看單一方塊時由上往下看的角度。 */
    private const val PITCH = 32f

    /** 觀看單一方塊時的水平角度。 */
    private const val YAW = 20f

    /**
     * 一個分類的全部頁面。
     *
     * @param category 分類。
     * @return 依換頁順序排列的頁面，至少一頁。
     */
    fun of(category: ThemePreviewCategory): List<ThemePreviewPage> = when (category) {
        ThemePreviewCategory.INTERFACE -> InterfacePreviewSample.entries.map(ThemePreviewPage::Interface)
        ThemePreviewCategory.BLOCKS -> blocks().map(::blockPage)
    }

    /**
     * 全部麻將桌與麻將凳，桌子在前。
     *
     * 物品標籤由伺服器提供，在主選單讀不到，所以也依方塊的種類尋找。
     *
     * @return 方塊。
     */
    private fun blocks(): List<Block> {
        val tables = BuiltInRegistries.BLOCK.filter { it is MahjongTableBlock } + tagged(ModItemTags.MAHJONG_TABLES)
        val stools = BuiltInRegistries.BLOCK.filter { it is MahjongStoolBlock } + tagged(ModItemTags.MAHJONG_STOOLS)
        return listOf(tables, stools).flatMap { group ->
            group.distinct().sortedBy { BuiltInRegistries.BLOCK.getKey(it).namespace != MinecraftModMetadata.MOD_ID }
        }
    }

    /**
     * 物品標籤中的方塊。
     *
     * @param tag 物品標籤。
     * @return 方塊。沒有進入世界時為空。
     */
    private fun tagged(tag: TagKey<Item>): List<Block> = BuiltInRegistries.ITEM.getTagOrEmpty(tag).mapNotNull { (it.value() as? BlockItem)?.block }

    /**
     * 建立一種方塊的頁面。
     *
     * @param block 方塊。
     * @return 頁面。
     */
    private fun blockPage(block: Block): ThemePreviewPage {
        val id = BuiltInRegistries.BLOCK.getKey(block)
        return ThemePreviewPage.Scene(
            name = block.name,
            content = ThemePreviewContent(definitions = setOf(id.withPath { "blockstates/$it.json" })),
            scene = GuideScene(
                blocks = if (block is MahjongTableBlock) GuideScenes.tableBlocks(block) else listOf(GuideSceneBlock(block.defaultBlockState(), BlockPos.ZERO)),
                figures = emptyList(),
                tiles = emptyList(),
                view = GuideSceneView(yawDegrees = YAW, pitchDegrees = PITCH),
                rotatable = true,
            ),
        )
    }
}
