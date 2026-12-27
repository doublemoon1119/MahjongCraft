package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.catalogue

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
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueContext
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongWinSituation
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.HongKongMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongFanTranslationKeys
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證香港麻將圖鑑涵蓋全部番種，且牌例符合正式的計番結果。 */
class HongKongCatalogueProviderTest {
    /** 圖鑑先列基本玩法，再依番數由低到高分頁，每個番種恰有一筆條目，放在自己番數的分頁。 */
    @Test
    fun `every fan has one entry on the page of its value`() {
        val catalogue = catalogue()
        val pages = HongKongFanType.entries.map { it.fan }.distinct().sorted()

        assertEquals(
            expected = listOf(BuiltInRuleCatalogueCategoryIds.BASICS) + pages.map { "mahjongcraft:hongkong/catalogue/category/fan_$it" },
            actual = catalogue.categories.map { it.id },
        )
        // 全部條目一起顯示時的順序與分頁相同。
        assertEquals(catalogue.categories.map { it.id }, catalogue.entries.map { it.categoryId }.distinct())
        assertEquals(HongKongCatalogueBasic.entries.size + HongKongFanType.entries.size, catalogue.entries.size)
        HongKongFanType.entries.forEach { type ->
            val entry = catalogue.entries.single { it.nameTranslationKey == HongKongFanTranslationKeys.keyFor(type) }
            assertEquals("mahjongcraft:hongkong/catalogue/category/fan_${type.fan}", entry.categoryId, type.name)
        }
    }

    /** 不使用花牌時，補花說明與花牌番種標示原因。使用花牌時只有門前清標示原因。 */
    @Test
    fun `flower entries and the concealed hand depend on the flower setting`() {
        fun unavailable(config: HongKongRuleConfig) = catalogue(config).entries
            .filter { it.unavailableReasonTranslationKey != null }
            .associate { it.nameTranslationKey to it.unavailableReasonTranslationKey }

        assertEquals(
            expected = (listOf(HongKongCatalogueBasic.Flowers.nameKey) + (ILLUSTRATED_FANS + HongKongFanType.NoFlowers).map(HongKongFanTranslationKeys::keyFor))
                .associateWith { HongKongCatalogueKeys.FLOWERS_UNAVAILABLE },
            actual = unavailable(HongKongRuleConfig(useFlowerTiles = false)),
        )
        assertEquals(
            expected = mapOf(HongKongFanTranslationKeys.keyFor(HongKongFanType.ConcealedHand) to HongKongCatalogueKeys.CONCEALED_HAND_UNAVAILABLE),
            actual = unavailable(HongKongRuleConfig()),
        )
    }

    /** 每副完整牌例都由正式的計番程式判定成立那個番種，且達到標準的起糊番數。 */
    @Test
    fun `every complete example scores its fan and can win`() {
        val mistakes = (HongKongFanType.entries - ILLUSTRATED_FANS).mapNotNull { type ->
            val example = hongKongCatalogueExample(type)
            val result = HongKongHandValueCalculator().calculate(contextOf(type, example))
            val isCorrect = example.completeHand && result.fanResults.any { it.type == type } && result.totalFan >= HongKongRuleConfig.STANDARD_MINIMUM_FAN
            if (isCorrect) null else "$type example scored ${result.totalFan} fan: ${result.fanResults.map { it.type }}"
        }

        assertEquals(emptyList(), mistakes)
    }

    /** 牌例的牌面都有內建素材，包含八張花牌。 */
    @Test
    fun `every example tile resolves a built-in asset`() {
        val registry = MinecraftTileAssetRegistryImpl().apply {
            BuiltInMinecraftMahjongExtension.registerTileAssets(this)
            HongKongMinecraftMahjongExtension.registerTileAssets(this)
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
    private fun catalogue(config: HongKongRuleConfig = HongKongRuleConfig()): RuleCatalogue = assertNotNull(HongKongCatalogueProvider().catalogue(config))

    /**
     * 將牌例轉成計番輸入。圈風是東、門風是南。
     *
     * @param type 牌例說明的番種。
     * @param example 完整牌例。
     * @return 計番輸入。
     */
    private fun contextOf(type: HongKongFanType, example: RuleCatalogueExample): HongKongHandValueContext = HongKongHandValueContext(
        hand = Hand(
            tiles = example.groups.filter { it.role == RuleCatalogueTileGroupRole.HAND }.flatMap { it.tiles }.map { FakeIdentifiedTileFactory.create(it.tile) },
            melds = example.groups.filter { it.role in MELD_ROLES }.map(::meldOf),
        ),
        winningTileValue = TileValue(example.groups.single { it.role == RuleCatalogueTileGroupRole.WINNING_TILE }.tiles.single().tile),
        isTsumo = type in SELF_DRAWN_FANS,
        roundWind = Wind.EAST,
        seatWind = if (type == HongKongFanType.HeavenlyHand) Wind.EAST else Wind.SOUTH,
        useFlowerTiles = type != HongKongFanType.ConcealedHand,
        situation = HongKongWinSituation(
            isLastWallTile = type == HongKongFanType.LastWallTile,
            consecutiveKongs = when (type) {
                HongKongFanType.KongReplacement -> 1
                HongKongFanType.ConsecutiveKongWin -> 2
                else -> 0
            },
            isRobbingKong = type == HongKongFanType.RobbingKong,
            isOpeningWin = type == HongKongFanType.HeavenlyHand || type == HongKongFanType.EarthlyHand,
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

        /** 只列出花牌、不是完整牌型的番種。 */
        val ILLUSTRATED_FANS: Set<HongKongFanType> = setOf(
            HongKongFanType.BigFlowerWin,
            HongKongFanType.SmallFlowerWin,
            HongKongFanType.FlowerSet,
            HongKongFanType.SeatFlower,
        )

        /** 牌例為自摸的番種。 */
        val SELF_DRAWN_FANS: Set<HongKongFanType> = setOf(
            HongKongFanType.HeavenlyHand,
            HongKongFanType.ConsecutiveKongWin,
            HongKongFanType.AllSequences,
            HongKongFanType.DragonTriplet,
            HongKongFanType.PrevailingWind,
            HongKongFanType.SeatWind,
            HongKongFanType.ConcealedHand,
            HongKongFanType.SelfDraw,
            HongKongFanType.KongReplacement,
            HongKongFanType.LastWallTile,
            HongKongFanType.NoFlowers,
        )
    }
}
