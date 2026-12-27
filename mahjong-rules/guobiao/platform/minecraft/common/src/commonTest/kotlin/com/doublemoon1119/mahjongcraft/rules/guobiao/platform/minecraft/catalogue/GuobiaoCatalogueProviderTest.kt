package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueExample
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueTileGroupRole
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.allTileAssetKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueContext
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoWinSituation
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.GuobiaoMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoFanTranslationKeys
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證國標麻將圖鑑涵蓋全部番種，且牌例符合正式的計番結果。 */
class GuobiaoCatalogueProviderTest {
    /** 圖鑑先列基本玩法，再依番數由低到高分頁，每個番種恰有一筆條目，放在自己番數的分頁。 */
    @Test
    fun `every fan has one entry on the page of its value`() {
        val catalogue = catalogue()
        val pages = GuobiaoFanType.entries.map { it.fan }.distinct().sorted()

        assertEquals(
            expected = listOf(BuiltInRuleCatalogueCategoryIds.BASICS) + pages.map { "mahjongcraft:guobiao/catalogue/category/fan_$it" },
            actual = catalogue.categories.map { it.id },
        )
        // 全部條目一起顯示時的順序與分頁相同。
        assertEquals(catalogue.categories.map { it.id }, catalogue.entries.map { it.categoryId }.distinct())
        assertEquals(GuobiaoCatalogueBasic.entries.size + GuobiaoFanType.entries.size, catalogue.entries.size)
        GuobiaoFanType.entries.forEach { type ->
            val entry = catalogue.entries.single { it.nameTranslationKey == GuobiaoFanTranslationKeys.keyFor(type) }
            assertEquals("mahjongcraft:guobiao/catalogue/category/fan_${type.fan}", entry.categoryId, type.name)
        }
    }

    /** 不使用花牌時，補花說明與花牌番種標示原因，其他條目不受影響。 */
    @Test
    fun `flower entries are unavailable without flower tiles`() {
        val unavailable = catalogue(GuobiaoRuleConfig(useFlowerTiles = false)).entries.filter { it.unavailableReasonTranslationKey != null }

        assertEquals(
            expected = listOf(GuobiaoCatalogueBasic.Flowers.nameKey, GuobiaoFanTranslationKeys.keyFor(GuobiaoFanType.FlowerTile)),
            actual = unavailable.map { it.nameTranslationKey },
        )
        assertTrue(unavailable.all { it.unavailableReasonTranslationKey == GuobiaoCatalogueKeys.FLOWERS_UNAVAILABLE })
        assertTrue(catalogue().entries.all { it.unavailableReasonTranslationKey == null })
    }

    /** 每副完整牌例都由正式的計番程式判定成立那個番種，且達到標準的起和番數。 */
    @Test
    fun `every complete example scores its fan and can win`() {
        val mistakes = (GuobiaoFanType.entries - GuobiaoFanType.FlowerTile).mapNotNull { type ->
            val example = guobiaoCatalogueExample(type)
            val result = GuobiaoHandValueCalculator().calculate(contextOf(type, example))
            val isCorrect = example.completeHand && result.fanResults.any { it.type == type } && result.isWinningHand
            if (isCorrect) null else "$type example scored ${result.qualifyingFan} fan: ${result.fanResults.map { it.type }}"
        }

        assertEquals(emptyList(), mistakes)
    }

    /** 牌例的牌面都有內建素材，包含八張花牌。 */
    @Test
    fun `every example tile resolves a built-in asset`() {
        val registry = MinecraftTileAssetRegistryImpl().apply {
            BuiltInMinecraftMahjongExtension.registerTileAssets(this)
            GuobiaoMinecraftMahjongExtension.registerTileAssets(this)
            freeze()
        }

        catalogue().entries.flatMap { it.examples }.flatMap { it.groups }.flatMap { it.tiles }.forEach { tile ->
            val key = tile.toAssetKey(registry)
            assertTrue(key in registry.allTileAssetKeys() && key != UNKNOWN_TILE_ASSET_KEY, "Example tile must resolve a known asset: $tile")
        }
    }

    /**
     * 建立圖鑑。
     *
     * @param config 規則設定。
     * @return 圖鑑。
     */
    private fun catalogue(config: GuobiaoRuleConfig = GuobiaoRuleConfig()): RuleCatalogue = assertNotNull(GuobiaoCatalogueProvider().catalogue(config))

    /**
     * 將牌例轉成計番輸入。圈風是東、門風是南。
     *
     * @param type 牌例說明的番種。
     * @param example 完整牌例。
     * @return 計番輸入。
     */
    private fun contextOf(type: GuobiaoFanType, example: RuleCatalogueExample): GuobiaoHandValueContext = GuobiaoHandValueContext(
        hand = Hand(
            tiles = example.groups.filter { it.role == RuleCatalogueTileGroupRole.HAND }.flatMap { it.tiles }.map { FakeIdentifiedTileFactory.create(it.tile) },
            melds = example.groups.filter { it.role in MELD_ROLES }.map(::meldOf),
        ),
        winningTileValue = TileValue(example.groups.single { it.role == RuleCatalogueTileGroupRole.WINNING_TILE }.tiles.single().tile),
        isTsumo = type in SELF_DRAWN_FANS,
        roundWind = Wind.EAST,
        seatWind = Wind.SOUTH,
        flowers = emptyList(),
        situation = GuobiaoWinSituation(
            isLastWallTile = type == GuobiaoFanType.LastTileDraw || type == GuobiaoFanType.LastTileClaim,
            isReplacementWin = type == GuobiaoFanType.OutWithReplacementTile,
            isRobbingKong = type == GuobiaoFanType.RobbingTheKong,
            isLastOfItsKind = type == GuobiaoFanType.LastTile,
        ),
    )

    /**
     * 將副露牌組轉成副露。
     *
     * @param group 副露牌組。
     * @return 副露。
     */
    private fun meldOf(group: RuleCatalogueTileGroup): Meld {
        val tiles = group.tiles.map { FakeIdentifiedTileFactory.create(it.tile) }
        val type = when (group.role) {
            RuleCatalogueTileGroupRole.OPEN_KAN -> MeldType.OpenKan
            RuleCatalogueTileGroupRole.CLOSED_KAN -> MeldType.ClosedKan
            else -> if (group.tiles.distinct().size == 1) MeldType.Pon else MeldType.Chi
        }
        val isClosed = type == MeldType.ClosedKan
        return Meld(
            type = type,
            tiles = tiles,
            sourceTile = if (isClosed) null else tiles.last(),
            sourceDirection = if (isClosed) RelativeDirection.Self else RelativeDirection.Left,
            publiclyRevealedTileIds = if (isClosed) emptySet() else tiles.map { it.id }.toSet(),
            faceDownTileIds = emptySet(),
        )
    }

    private companion object {
        /** 副露的牌組角色。 */
        val MELD_ROLES: Set<RuleCatalogueTileGroupRole> = setOf(
            RuleCatalogueTileGroupRole.OPEN_MELD,
            RuleCatalogueTileGroupRole.OPEN_KAN,
            RuleCatalogueTileGroupRole.CLOSED_KAN,
        )

        /** 牌例為自摸的番種。 */
        val SELF_DRAWN_FANS: Set<GuobiaoFanType> = setOf(
            GuobiaoFanType.LastTileDraw,
            GuobiaoFanType.OutWithReplacementTile,
            GuobiaoFanType.FullyConcealedHand,
            GuobiaoFanType.SelfDrawn,
        )
    }
}
