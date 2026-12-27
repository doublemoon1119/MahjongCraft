package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongStoolBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneBox
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScenes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideViewer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongScoringStickStacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongTileItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.ModItemTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TILE_BACK_PREVIEW_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.allTileAssetKeys
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block

/**
 * 各個預覽分類的頁面。擴充的內容自動列出，排在內建之後。
 *
 * @property tiles 全部麻將牌的牌面。
 * @property hudTileAssetKeys HUD 範例中出現的牌面資源鍵。
 */
internal class ThemePreviewPages(
    private val tiles: MinecraftTileAssetRegistry,
    private val hudTileAssetKeys: Set<String>,
) {
    /** 找出每一頁用到的模型與圖片。 */
    private val contents = ThemePreviewContents(tiles)

    /**
     * 一個分類的全部頁面。
     *
     * @param category 分類。
     * @return 依換頁順序排列的頁面，至少一頁。
     */
    fun of(category: ThemePreviewCategory): List<ThemePreviewPage> = when (category) {
        ThemePreviewCategory.INTERFACE -> InterfacePreviewSample.entries.map { sample ->
            val content = when (sample) {
                InterfacePreviewSample.MENUS -> contents.of(sample, emptySet())
                InterfacePreviewSample.HUD -> contents.of(sample, hudTileAssetKeys)
                InterfacePreviewSample.MOUSE_MODE -> MouseModeDemoRenderer.scene.let { scene ->
                    contents.of(sample, hudTileAssetKeys + UNKNOWN_TILE_ASSET_KEY + TILE_BACK_PREVIEW_ASSET_KEY + scene.tiles.mapNotNull { it.assetKey }) + contents.of(scene) + contents.ofItems(listOf(ModItems.MAHJONG_DICE))
                }
            }
            ThemePreviewPage.Interface(sample = sample, content = content)
        }
        ThemePreviewCategory.ENTITIES -> listOf(
            entityPage(ModEntities.mahjongTile, ThemePreviewObjectScenes.tiles()),
            scenePage(Component.translatable(MinecraftThemeScreenKeys.PREVIEW_ENTITIES_TILE_SET), ThemePreviewObjectScenes.tileSet()),
            entityPage(ModEntities.mahjongDice, ThemePreviewObjectScenes.dice()),
            entityPage(ModEntities.mahjongScoringStick, ThemePreviewObjectScenes.scoringSticks()),
            entityPage(ModEntities.mahjongRuler, ThemePreviewObjectScenes.rulers()),
            entityPage(ModEntities.mahjongBot, ThemePreviewObjectScenes.bot()),
        )
        ThemePreviewCategory.BLOCKS -> blocks().map(::blockPage)
        ThemePreviewCategory.ITEMS -> itemPages()
        ThemePreviewCategory.SCENES -> listOf(
            scenePage(Component.translatable(MinecraftThemeScreenKeys.PREVIEW_SCENES_START), GuideScenes.tableStart(GuideViewer.current()).copy(frame = TABLE_FRAME)),
            scenePage(Component.translatable(MinecraftThemeScreenKeys.PREVIEW_SCENES_PLAYING), GuideScenes.tableOverview(GuideScenes.EXAMPLE_HAND, GuideViewer.current()).copy(frame = TABLE_FRAME)),
        )
    }

    /**
     * 建立一種實體的頁面。
     *
     * @param type 實體種類，頁名使用它的名稱。
     * @param scene 場景。
     * @return 頁面。
     */
    private fun entityPage(type: EntityType<*>, scene: GuideScene): ThemePreviewPage = scenePage(type.description, scene)

    /**
     * 建立一個場景的頁面。
     *
     * @param name 頁名。
     * @param scene 場景。
     * @return 頁面。
     */
    private fun scenePage(name: Component, scene: GuideScene): ThemePreviewPage = ThemePreviewPage.Scene(name = name, content = contents.of(scene), scene = scene)

    /**
     * 全部物品的頁面：標準牌身的牌、透明牌等其他牌身的牌，最後是其他物品。一頁放不下時分成多頁。
     *
     * @return 頁面。
     */
    private fun itemPages(): List<ThemePreviewPage> {
        val (standard, styled) = tiles.allTileAssetKeys().partition { tiles.findBodyAppearance(it) == null }
        val others = listOf(ItemStack(ModItems.MAHJONG_DICE), ItemStack(ModItems.MAHJONG_HANDBOOK)) +
            MahjongScoringStickDenomination.entries.map(MahjongScoringStickStacks::of) +
            ModItems.MAHJONG_RULERS.values.map(::ItemStack) +
            blocks().map(::ItemStack)
        return tilePages(MinecraftThemeScreenKeys.PREVIEW_ITEMS_TILES, standard) +
            tilePages(MinecraftThemeScreenKeys.PREVIEW_ITEMS_OTHER_TILES, styled) +
            others.chunked(ThemePreviewItemGrid.CAPACITY).map { stacks ->
                ThemePreviewPage.Items(
                    name = Component.translatable(MinecraftThemeScreenKeys.PREVIEW_ITEMS_OTHER),
                    content = contents.ofItems(stacks.map(ItemStack::getItem).toSet()),
                    stacks = stacks,
                )
            }
    }

    /**
     * 建立麻將牌物品的頁面。
     *
     * @param nameKey 頁名的翻譯鍵。
     * @param assetKeys 牌面資源鍵。
     * @return 頁面。沒有牌時為空。
     */
    private fun tilePages(nameKey: String, assetKeys: List<String>): List<ThemePreviewPage> = assetKeys.chunked(ThemePreviewItemGrid.CAPACITY).map { keys ->
        ThemePreviewPage.Items(
            name = Component.translatable(nameKey),
            content = contents.ofTiles(keys),
            stacks = keys.map { key -> ItemStack(ModItems.MAHJONG_TILE).also { MahjongTileItem.writeTileAssetKey(it, key) } },
        )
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
    private fun blockPage(block: Block): ThemePreviewPage = scenePage(
        name = block.name,
        scene = GuideScene(
            blocks = if (block is MahjongTableBlock) GuideScenes.tableBlocks(block) else listOf(GuideSceneBlock(block.defaultBlockState(), BlockPos.ZERO)),
            figures = emptyList(),
            tiles = emptyList(),
            view = GuideSceneView(yawDegrees = YAW, pitchDegrees = PITCH),
            rotatable = true,
        ),
    )

    private companion object {
        /** 觀看單一方塊時由上往下看的角度。 */
        const val PITCH = 32f

        /** 觀看單一方塊時的水平角度。 */
        const val YAW = 20f

        /** 牌桌場景框住的範圍，包含桌椅與上方的面板。地板的角落可以延伸到預覽框外，讓牌桌大一點。 */
        val TABLE_FRAME = GuideSceneBox(minX = -1.7, minY = -0.2, minZ = -1.7, maxX = 2.7, maxY = 2.9, maxZ = 2.7)
    }
}
