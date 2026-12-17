package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableAddedKanPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
/** 驗證桌面牌位配置的登記、查詢與內建規則的登記。 */
class TableTileLayoutProfileRegistryTest {
    /** 已登記的規則取得自己的配置，未登記的規則取得標準配置。 */
    @Test
    fun `registered rules get their profile and others get the standard one`() {
        val profile = TableTileLayoutProfile(wallInset = 0.07)
        val registry = TableTileLayoutProfileRegistryImpl()
        registry.register(TableTileLayoutProfileDefinition("example:rule", profile))

        assertSame(profile, registry.profileFor("example:rule"))
        assertSame(TableTileLayoutProfile.STANDARD, registry.profileFor("example:unknown"))
        assertEquals(setOf("example:rule"), registry.registrationKeys)
    }

    /** 移出牌上限照登記回傳，未登記的規則為 0，負數在建立登記時就被拒絕。 */
    @Test
    fun `set-aside tile limits come from the registration`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        registry.register(TableTileLayoutProfileDefinition("example:rule", TableTileLayoutProfile.STANDARD, setAsideTileLimit = 3))

        assertEquals(3, registry.setAsideTileLimitFor("example:rule"))
        assertEquals(0, registry.setAsideTileLimitFor("example:unknown"))
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfileDefinition("example:other", TableTileLayoutProfile.STANDARD, setAsideTileLimit = -1) }
    }

    /** 內建規則登記的移出牌上限：台麻是八張花牌，三人日麻是四張北，四人日麻不移出牌。 */
    @Test
    fun `built in rules declare their set-aside tile limits`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(registry) }

        assertEquals(
            expected = mapOf(RiichiRuleModuleIds.RIICHI to 0, RiichiRuleModuleIds.THREE_PLAYER to 4, TaiwanRuleModuleIds.TAIWAN to 8),
            actual = registry.registrationKeys.associateWith(registry::setAsideTileLimitFor),
        )
    }

    /** 重複登記、未命名空間的識別碼與凍結後登記都會被拒絕。 */
    @Test
    fun `duplicate, unnamespaced and frozen registrations are rejected`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        registry.register(TableTileLayoutProfileDefinition("example:rule", TableTileLayoutProfile.STANDARD))

        assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("example:rule", TableTileLayoutProfile.STANDARD)) }
        assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("rule", TableTileLayoutProfile.STANDARD)) }
        registry.freeze()
        assertFailsWith<IllegalStateException> { registry.register(TableTileLayoutProfileDefinition("example:other", TableTileLayoutProfile.STANDARD)) }
    }

    /** 副露放在牌牆與手牌之間時，標準 17 墩牌牆往桌心移動得不夠的配置在登記時就被拒絕，訊息寫出需要的內縮距離。 */
    @Test
    fun `melds between the wall and the hand need enough wall inset at registration`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        val melds = TableTileLayoutProfile(meldArea = TableMeldArea.BETWEEN_WALL_AND_HAND, addedKan = TableAddedKanPlacement.IN_ROW)
        val shortfall = MahjongTileTableLayout.frontMeldWallShortfall(MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE, melds)

        val error = assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("example:tight", melds)) }
        assertTrue("wall inset above $shortfall" in error.message.orEmpty(), error.message)
        registry.register(TableTileLayoutProfileDefinition("example:roomy", melds.copy(wallInset = shortfall + INSET_MARGIN)))
        registry.register(TableTileLayoutProfileDefinition("example:small", melds.copy(wallInset = shortfall + INSET_MARGIN, tileScale = SMALL_SCALE)))
        assertEquals(setOf("example:roomy", "example:small"), registry.registrationKeys)
    }

    /** 內建的四人日麻、三人日麻與台麻都登記了配置。 */
    @Test
    fun `built in rules register table tile layout profiles`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(registry) }

        assertEquals(
            expected = setOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER, TaiwanRuleModuleIds.TAIWAN),
            actual = registry.registrationKeys,
        )
    }

    /** 只有散放牌河的台麻標示最後打出的牌，日麻照順序排的牌河不標示。 */
    @Test
    fun `only taiwan highlights the latest discard`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(registry) }

        assertEquals(
            expected = setOf(TaiwanRuleModuleIds.TAIWAN),
            actual = registry.registrationKeys.filter { registry.profileFor(it).highlightsLatestDiscard }.toSet(),
        )
    }

    private companion object {
        /** 比剛好需要的內縮再多一點。 */
        const val INSET_MARGIN = 0.01

        /** 縮小的牌。 */
        const val SMALL_SCALE = 0.6
    }
}
