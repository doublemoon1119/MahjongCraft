package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableAddedKanPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 驗證桌面牌位配置的登記、查詢與內建規則的登記。 */
class TableTileLayoutProfileRegistryTest {
    /** 已登記的規則取得自己的配置，未登記的規則取得標準配置。 */
    @Test
    fun `registered rules get their profile and others get the standard one`() {
        val profile = TableTileLayoutProfile(wallInset = 0.03)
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

    /** 正要交給其他玩家的牌區照登記回傳；標準配置的牌牆不碰到走道，牌牆往桌心收到走道上的配置在登記時被拒絕。 */
    @Test
    fun `passing areas come from the registration and need a clear lane`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        registry.register(TableTileLayoutProfileDefinition("example:rule", TableTileLayoutProfile.STANDARD, passingAreaIds = setOf("example:passing")))

        assertEquals(setOf("example:passing"), registry.passingAreaIdsFor("example:rule"))
        assertEquals(emptySet(), registry.passingAreaIdsFor("example:unknown"))
        assertTrue(MahjongTileTableLayout.passingLaneWallShortfall(TableTileLayoutProfile.STANDARD) <= 0.0)
        assertFailsWith<IllegalArgumentException> { TableTileLayoutProfileDefinition("example:other", TableTileLayoutProfile.STANDARD, passingAreaIds = setOf("passing")) }
        val narrow = TableTileLayoutProfile(wallInset = 0.5, discardArea = TableDiscardArea.SCATTERED)
        registry.register(TableTileLayoutProfileDefinition("example:narrow", narrow))
        assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("example:blocked", narrow, passingAreaIds = setOf("example:passing"))) }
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

    /** 牌河排成整齊的列時，牌牆內縮得讓相鄰兩家的牌河往桌心收到碰在一起的配置在登記時被拒絕；散放的牌河不受影響。 */
    @Test
    fun `rows rivers that would meet at the centre are rejected at registration`() {
        val registry = TableTileLayoutProfileRegistryImpl()

        assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("example:crowded", TableTileLayoutProfile(wallInset = WIDE_INSET))) }
        registry.register(TableTileLayoutProfileDefinition("example:scattered", TableTileLayoutProfile(wallInset = WIDE_INSET, discardArea = TableDiscardArea.SCATTERED)))
        registry.register(TableTileLayoutProfileDefinition("example:narrow", TableTileLayoutProfile(wallInset = NARROW_INSET)))
        assertEquals(setOf("example:scattered", "example:narrow"), registry.registrationKeys)
    }

    /**
     * 標準牌牆下，散放的牌河避開桌面局況的中央方塊就排不出位置的配置，登記時就被拒絕，訊息寫出規則與調整方式。
     * 開局前依實際的牌牆再檢查一次：同樣的配置配上更長的牌牆就放得下。牌牆沒有實際擺出來時也依規則的牌牆布局判斷，與擺牌時一致。
     * 規則沒有牌牆布局時，中央那一排公開牌再占去剩下的位置。
     */
    @Test
    fun `scattered rivers without room outside the centre block are rejected`() {
        fun profile(inset: Double) = TableTileLayoutProfile(wallInset = inset, discardArea = TableDiscardArea.SCATTERED)
        val registry = TableTileLayoutProfileRegistryImpl()
        val error = assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("example:full", profile(NO_ROOM_INSET))) }
        assertTrue(listOf("example:full", "lower the wall inset or the wall yaw").all { it in error.message.orEmpty() }, error.message)
        val closed = assertFailsWith<IllegalArgumentException> { registry.register(TableTileLayoutProfileDefinition("example:closed", profile(NOTHING_FITS_INSET))) }
        assertTrue("lower the wall inset or the wall yaw" in closed.message.orEmpty(), closed.message)
        registry.register(TableTileLayoutProfileDefinition("example:roomy", profile(inset = 0.0)))
        assertEquals(setOf("example:roomy"), registry.registrationKeys)
        MahjongTileTableLayout.requireScatterRoom(profile(NO_ROOM_INSET), VERY_LONG_WALL_STACKS, centerRowTileLimit = 0)

        val walled = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig())
        assertTrue(MahjongTileTableLayout.tableFitProblem(walled, playerCount = 4, tileLayout = profile(NO_ROOM_INSET)) != null)
        assertNull(MahjongTileTableLayout.tableFitProblem(walled, playerCount = 4, tileLayout = profile(FITTING_INSET)))

        val longWallNotBuilt = WalllessRule(wallStacks = VERY_LONG_WALL_STACKS)
        assertNull(MahjongTileTableLayout.tableFitProblem(longWallNotBuilt, playerCount = 4, tileLayout = profile(NO_ROOM_INSET)))
        assertTrue(MahjongTileTableLayout.tableFitProblem(WalllessRule(wallStacks = null), playerCount = 4, tileLayout = profile(FITTING_INSET)) != null)
        assertNull(MahjongTileTableLayout.tableFitProblem(WalllessRule(wallStacks = null), playerCount = 4, tileLayout = profile(inset = 0.0)))
    }

    /** 放不下牌的配置不能開局，但舊版本已經開局的對局與牌譜仍能擺出每一張捨牌。桌心也放不下時疊在一起。 */
    @Test
    fun `rounds that an earlier version started without room still place every discard`() {
        val discards = List(DISCARD_COUNT) { index -> ScatteredDiscardEntry(tileId = Uuid.random(), seatIndex = index % 4, isTaken = false) }
        fun positions(inset: Double) = MahjongTileTableLayout.scatteredDiscardPlacements(
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
            tileLayout = TableTileLayoutProfile(wallInset = inset, discardArea = TableDiscardArea.SCATTERED),
            wallStacksPerSide = null,
            centerRowTileLimit = 0,
            patternSeed = ScatteredDiscardLayout.PATTERN_SEEDS.first(),
            discards = discards,
        )

        listOf(NO_ROOM_INSET, NOTHING_FITS_INSET).forEach { inset ->
            val placements = positions(inset)
            assertEquals(discards.map { it.tileId }.toSet(), placements.keys)
            assertEquals(DISCARD_COUNT, placements.values.map { Triple(it.x, it.y, it.z) }.toSet().size, "inset $inset")
        }
    }

    /**
     * 不擺出牌牆的日麻。
     *
     * @property wallStacks 牌牆布局每面的墩數。為 null 時沒有牌牆布局。
     * @property riichi 提供其餘行為的日麻規則。
     */
    private class WalllessRule(
        private val wallStacks: Int?,
        private val riichi: RiichiRuleModule = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig(buildsWall = false)),
    ) : MahjongRuleModule<RiichiRuleConfig> by riichi {
        override fun createWallLayout(playerCount: Int): TileWallLayout? = wallStacks?.let { stacks ->
            object : TileWallLayout by riichi.createWallLayout(playerCount) {
                override fun sideStackCounts(): List<Int> = List(playerCount) { stacks }
            }
        }
    }

    /** 內建規則整齊排列的牌河都放得下角落，散放的牌河都登記得進去。 */
    @Test
    fun `built in rows fit the corner`() {
        val registry = TableTileLayoutProfileRegistryImpl()
        BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(registry) }

        val rows = (registry.registrationKeys.map(registry::profileFor) + TableTileLayoutProfile.STANDARD).filter { it.discardArea == TableDiscardArea.ROWS }
        rows.forEach { assertTrue(MahjongTileTableLayout.discardCornerFits(it), "$it") }
    }

    /** 斜擺又不內縮時，標準 17 墩的牌牆仍在桌面上，登記得進去；18 墩的牌牆兩端超出桌面，建立牌牆投影時拒絕。 */
    @Test
    fun `a tilted long wall that leaves the tabletop is rejected when the wall length is known`() {
        val tilted = TableTileLayoutProfile(wallYaw = STEEP_YAW, discardArea = TableDiscardArea.SCATTERED)
        TableTileLayoutProfileRegistryImpl().register(TableTileLayoutProfileDefinition("example:tilted", tilted))

        assertTrue(MahjongTileTableLayout.wallTableOverhang(MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE, tilted) <= 0.0)
        assertTrue(MahjongTileTableLayout.wallTableOverhang(LONG_WALL_STACKS, tilted) > 0.0)
        assertFailsWith<IllegalArgumentException> { MahjongTileTableLayout.requireWallFits(LONG_WALL_STACKS, tilted) }
        MahjongTileTableLayout.requireWallFits(LONG_WALL_STACKS, tilted.copy(wallInset = WIDE_INSET))
    }

    /** 開局前依房間選項算出規則實際的牌牆墩數：有花牌的台麻 18 墩在斜擺又不內縮時放不下；不砌牌牆的玩法沒有牌牆要放。 */
    @Test
    fun `the table fit check uses the wall the room options build`() {
        val tilted = TableTileLayoutProfile(wallYaw = STEEP_YAW, discardArea = TableDiscardArea.SCATTERED)
        val flowers = TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig())
        val noFlowers = TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig(useFlowerTiles = false))
        val wallless = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig(buildsWall = false))

        assertTrue(MahjongTileTableLayout.tableFitProblem(flowers, playerCount = 4, tileLayout = tilted) != null)
        assertNull(MahjongTileTableLayout.tableFitProblem(noFlowers, playerCount = 4, tileLayout = tilted))
        assertNull(MahjongTileTableLayout.tableFitProblem(wallless, playerCount = 4, tileLayout = TableTileLayoutProfile(wallYaw = TableTileLayoutProfile.MAX_WALL_YAW)))
        assertNull(MahjongTileTableLayout.tableFitProblem(flowers, playerCount = 4, tileLayout = tilted.copy(wallInset = WIDE_INSET)))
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

        /** 比標準牌牆長得多的墩數。 */
        const val VERY_LONG_WALL_STACKS = 21

        /** 標準牌牆下，散放的牌河避開中央方塊就排不出位置的內縮距離。 */
        const val NO_ROOM_INSET = 0.58

        /** 連桌心都排不出位置的內縮。 */
        const val NOTHING_FITS_INSET = 1.0

        /** 一局打出的捨牌張數。 */
        const val DISCARD_COUNT = 24

        /** 標準牌牆下，散放的牌河在中央方塊以外還有位置，但容不下再多一排公開牌的內縮距離。 */
        const val FITTING_INSET = 0.56

        /** 縮小的牌。 */
        const val SMALL_SCALE = 0.6

        /** 讓整齊排列的牌河往桌心收到相鄰兩家碰在一起的內縮距離。 */
        const val WIDE_INSET = 0.105

        /** 整齊排列的牌河往桌心收之後相鄰兩家仍不相碰的內縮距離。 */
        const val NARROW_INSET = 0.04

        /** 讓 18 墩牌牆在不內縮時超出桌面的斜擺角度，16/256 圈。 */
        const val STEEP_YAW = 22.5

        /** 比標準牌牆長的墩數，例如台麻有花牌時。 */
        const val LONG_WALL_STACKS = 18
    }
}
