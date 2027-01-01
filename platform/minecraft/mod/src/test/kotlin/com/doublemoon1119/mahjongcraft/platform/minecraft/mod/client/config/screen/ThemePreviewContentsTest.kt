package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneFigure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScenePlayerInfo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRoundInfo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileStyles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證從場景找出的模型與圖片。 */
class ThemePreviewContentsTest {
    /** 登記了透明牌的牌面。 */
    private val tiles = MinecraftTileAssetRegistryImpl().apply {
        register(BuiltInMinecraftTileAppearances.DEFAULT)
        register(BuiltInMinecraftTileAppearances.TRANSPARENT)
        BuiltInMinecraftTileStyles.TRANSPARENT.forEach(::register)
        freeze()
    }

    /** 受測的對應。 */
    private val contents = ThemePreviewContents(tiles)

    /** 準備原版登記表。 */
    @BeforeTest
    fun setUp() = MinecraftTestBootstrap.ensure()

    /** 方塊由方塊狀態檔案找起，同一種方塊只算一次。 */
    @Test
    fun `blocks start from their block states`() {
        val block = GuideSceneBlock(Blocks.STONE.defaultBlockState(), BlockPos.ZERO)
        assertEquals(setOf(resourceId("minecraft", "blockstates/stone.json")), contents.of(scene(blocks = listOf(block, block))).definitions)
    }

    /** 一張牌用到牌面、牌身與模型。 */
    @Test
    fun `a tile uses its face its body and its model`() {
        val content = contents.of(scene(tiles = listOf(tile("m1"))))
        assertEquals(setOf(texture("m1"), texture("cover")), content.textures)
        assertEquals(setOf(resourceId("mahjongcraft", "models/item/mahjong_tile/mahjong_tile_m1.json")), content.definitions)
    }

    /** 透明牌使用自己的牌身，不是標準牌身。 */
    @Test
    fun `a transparent tile uses the transparent body`() {
        val content = contents.of(scene(tiles = listOf(tile("transparent_m1"))))
        assertEquals(setOf(texture("transparent_m1"), texture("cover_transparent")), content.textures)
    }

    /** 看不到牌面的牌使用未知牌面與基本模型。 */
    @Test
    fun `a hidden tile uses the unknown face`() {
        val content = contents.of(scene(tiles = listOf(tile(null))))
        assertEquals(setOf(resourceId(BuiltInMinecraftTileAppearances.DEFAULT.unknownFaceTextureId), texture("cover")), content.textures)
        assertEquals(setOf(resourceId("mahjongcraft", "models/item/mahjong_tile_base.json")), content.definitions)
    }

    /** 機器人同時用到四肢的模型與正面的牌。 */
    @Test
    fun `a bot uses its limbs and its face`() {
        val content = contents.of(scene(figures = listOf(GuideSceneFigure(faceAssetKey = "east", x = 0.0, y = 0.0, z = 0.0, yaw = 0f, seated = false))))
        assertTrue(resourceId("mahjongcraft", "models/entity/mahjong_bot_limb.json") in content.definitions)
        assertTrue(texture("east") in content.textures)
    }

    /** HUD 上的牌直接以圖片畫出，透明牌使用另外的平面圖片。 */
    @Test
    fun `flat tiles use their flat images`() {
        val content = contents.of(InterfacePreviewSample.HUD, setOf("s5", "transparent_m1"))
        assertEquals(setOf(texture("s5"), texture("transparent_m1_preview")), content.images)
        assertEquals(emptySet(), content.textures)
        assertTrue(resourceId("mahjongcraft", InterfaceBackground.HUD_ANALYSIS.texturePath) in content.backgrounds)
    }

    /** 滑鼠模式的一頁列出牌提示、骰子結果與不能按的按鈕的底圖。 */
    @Test
    fun `the mouse mode page uses its panels and buttons`() {
        val backgrounds = contents.of(InterfacePreviewSample.MOUSE_MODE, emptySet()).backgrounds
        listOf(InterfaceBackground.WORLD_TILE_POPUP, InterfaceBackground.WORLD_DICE, InterfaceBackground.BUTTON_DISABLED, InterfaceBackground.WORLD_ROUND_INFO).forEach {
            assertTrue(resourceId("mahjongcraft", it.texturePath) in backgrounds, "The page must list $it")
        }
    }

    /** 玩家資訊面板上的 AI 頭像是未知牌面。 */
    @Test
    fun `player panels use the unknown face`() {
        val content = contents.of(scene().copy(playerInfo = GuideScenePlayerInfo(players = emptyList(), dealerPlayerId = null, shownSeats = emptySet(), x = 0.0, y = 0.0, z = 0.0)))
        assertEquals(setOf(resourceId(BuiltInMinecraftTileAppearances.DEFAULT.unknownFaceTextureId)), content.images)
    }

    /** 面板的底圖另外列出，不當成物品或方塊的圖片。 */
    @Test
    fun `panel backgrounds are listed apart from model images`() {
        val content = contents.of(scene().copy(roundInfo = GuideSceneRoundInfo(lines = emptyList(), x = 0.0, y = 0.0, z = 0.0)))
        assertEquals(setOf(resourceId("mahjongcraft", InterfaceBackground.WORLD_ROUND_INFO.texturePath)), content.backgrounds)
        assertEquals(emptySet(), content.textures)
    }

    /**
     * 建立場景。
     *
     * @param blocks 方塊。
     * @param figures 機器人。
     * @param tiles 牌。
     * @return 場景。
     */
    private fun scene(
        blocks: List<GuideSceneBlock> = emptyList(),
        figures: List<GuideSceneFigure> = emptyList(),
        tiles: List<GuideSceneTile> = emptyList(),
    ): GuideScene = GuideScene(blocks = blocks, figures = figures, tiles = tiles, view = GuideSceneView(yawDegrees = 0f, pitchDegrees = 0f))

    /**
     * 建立原點上的一張牌。
     *
     * @param assetKey 牌面資源鍵。
     * @return 牌。
     */
    private fun tile(assetKey: String?): GuideSceneTile = GuideSceneTile(assetKey = assetKey, x = 0.0, y = 0.0, z = 0.0, yaw = 0f)

    /**
     * 牌的圖片檔案。
     *
     * @param name 圖片名稱中牌面的部分。
     * @return 檔案位置。
     */
    private fun texture(name: String): Identifier = resourceId("mahjongcraft", "textures/item/mahjong_tile/mahjong_tile_$name.png")
}
