package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongRulerModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.tileModelResourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.tilePreviewTexture
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.tileTextureResourceId
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.Item

/**
 * 找出預覽的東西用到哪些模型與圖片。
 *
 * @property tiles 麻將牌的模型與圖片。
 */
internal class ThemePreviewContents(private val tiles: MinecraftTileAssetRegistry) {
    /**
     * 一個場景用到的內容。
     *
     * @param scene 場景。
     * @return 場景中全部東西用到的檔案。
     */
    fun of(scene: GuideScene): ThemePreviewContent = buildSet {
        scene.blocks.mapTo(this) { block ->
            ThemePreviewContent(definitions = setOf(BuiltInRegistries.BLOCK.getKey(block.state.block).withPath { "blockstates/$it.json" }))
        }
        scene.tiles.mapTo(this) { tile(it.assetKey) }
        scene.figures.mapTo(this) { tile(it.faceAssetKey) }
        if (scene.figures.isNotEmpty()) add(model(BuiltInAiCharacters.TILE_MASCOT_LIMB_MODEL_ID))
        scene.props.mapTo(this, ::prop)
        if (scene.roundInfo != null) add(background(InterfaceBackground.WORLD_ROUND_INFO))
        if (scene.tableStatus != null) add(background(InterfaceBackground.WORLD_TABLE_STATUS))
        if (scene.playerInfo != null) {
            add(background(InterfaceBackground.WORLD_PLAYER_INFO))
            add(ofFlatTiles(setOf(UNKNOWN_TILE_ASSET_KEY)))
        }
    }.fold(EMPTY, ThemePreviewContent::plus)

    /**
     * 一組畫面與 HUD 範例用到的內容。
     *
     * @param sample 範例。
     * @param tileAssetKeys 範例中出現的牌面資源鍵。
     * @return 用到的檔案。
     */
    fun of(sample: InterfacePreviewSample, tileAssetKeys: Set<String>): ThemePreviewContent = sample.backgrounds.map(::background).fold(ofFlatTiles(tileAssetKeys), ThemePreviewContent::plus)

    /**
     * 平面顯示的牌面用到的內容，例如操作面板上的牌與沒有皮膚的 AI 頭像。
     *
     * @param assetKeys 牌面資源鍵。
     * @return 用到的檔案。
     */
    private fun ofFlatTiles(assetKeys: Set<String>): ThemePreviewContent = ThemePreviewContent(images = assetKeys.mapTo(mutableSetOf()) { resourceId(tilePreviewTexture(it, tiles).resourceId) })

    /**
     * 一組麻將牌物品用到的內容。
     *
     * @param assetKeys 牌面資源鍵。
     * @return 用到的檔案。
     */
    fun ofTiles(assetKeys: List<String>): ThemePreviewContent = assetKeys.map(::tile).fold(item(ModItems.MAHJONG_TILE), ThemePreviewContent::plus)

    /**
     * 一組物品用到的內容。
     *
     * @param items 麻將牌以外的物品。
     * @return 用到的檔案。
     */
    fun ofItems(items: Collection<Item>): ThemePreviewContent = items.map(::item).fold(EMPTY, ThemePreviewContent::plus)

    /**
     * 一張牌用到的內容。
     *
     * @param assetKey 牌面資源鍵。看不到牌面時為 null。
     * @return 用到的檔案。
     */
    private fun tile(assetKey: String?): ThemePreviewContent {
        val body = assetKey?.let(tiles::findBodyAppearance) ?: BuiltInMinecraftTileAppearances.DEFAULT
        val face = assetKey?.let { tileTextureResourceId(it, tiles) } ?: body.unknownFaceTextureId
        val images = ThemePreviewContent(textures = setOf(resourceId(face), resourceId(body.coverTextureId)))
        return images + model(assetKey?.let { tileModelResourceId(it, tiles) } ?: BASE_TILE_MODEL)
    }

    /**
     * 一件麻將用品用到的內容。
     *
     * @param prop 麻將用品。
     * @return 用到的檔案。
     */
    private fun prop(prop: GuideSceneProp): ThemePreviewContent = when (prop) {
        is GuideSceneProp.Dice -> item(ModItems.MAHJONG_DICE)
        is GuideSceneProp.ScoringStick -> item(ModItems.MAHJONG_SCORING_STICK)
        is GuideSceneProp.Ruler -> ThemePreviewContent(images = setOf(MahjongRulerModel.TEXTURE))
    }

    /**
     * 一種物品的模型。
     *
     * @param item 物品。
     * @return 用到的檔案。
     */
    private fun item(item: Item): ThemePreviewContent = ThemePreviewContent(definitions = setOf(BuiltInRegistries.ITEM.getKey(item).withPath { "models/item/$it.json" }))

    /**
     * 一個模型。
     *
     * @param id 模型的完整 ID。
     * @return 用到的檔案。
     */
    private fun model(id: String): ThemePreviewContent = ThemePreviewContent(definitions = setOf(resourceId(id).withPath { "models/$it.json" }))

    /**
     * 一種面板的底圖。
     *
     * @param background 面板。
     * @return 用到的檔案。
     */
    private fun background(background: InterfaceBackground): ThemePreviewContent = ThemePreviewContent(backgrounds = setOf(resourceId(MinecraftModMetadata.MOD_ID, background.texturePath)))

    private companion object {
        /** 不使用任何檔案。 */
        val EMPTY = ThemePreviewContent()

        /** 看不到牌面的牌使用的模型。 */
        const val BASE_TILE_MODEL = "${MinecraftModMetadata.MOD_ID}:item/mahjong_tile_base"
    }
}
