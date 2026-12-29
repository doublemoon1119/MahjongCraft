package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugRandomness
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [AutotestMatchSeeds] 判斷種子的條件：接受的種子在第一局中，沒有人能在第一次摸牌後宣告九種九牌。 */
class AutotestMatchSeedsTest {
    @AfterTest
    fun release() = DebugRandomness.release()

    @Test
    fun `an accepted seed never lets a player declare nine terminals and honors`() {
        DebugRandomness.fix("accepted-seeds")
        val seeds = List(SEEDS) { DebugRandomness.matchSeed() }
        val accepted = seeds.filter { AutotestMatchSeeds.dealsQuietly(it, MODULE, PLAYERS.size) }
        assertTrue(accepted.size in 1 until seeds.size, "${accepted.size} of ${seeds.size} accepted")
        assertEquals(seeds.filter { mostKinds(it) + 1 < NINE_KINDS }, accepted)
    }

    /**
     * 第一局起手么九牌種類最多的一家有幾種。
     *
     * @param seed 種子。
     * @return 種類數。
     */
    private fun mostKinds(seed: MatchSeed): Int = GameInitializer.initialize(
        id = Uuid.NIL,
        playerIds = PLAYERS,
        module = MODULE,
        randomness = seed.roundRandomness(roundOrdinal = 0),
    ).tableState.players.maxOf { player -> player.hand.tiles.filter { it.tile.isTerminal || it.tile.isHonor }.distinctBy { it.tile }.size }

    private companion object {
        /** 檢查的種子數。 */
        const val SEEDS = 200

        /** 九種九牌需要的種類數。 */
        const val NINE_KINDS = 9

        /** 立直麻將的規則模組。 */
        val MODULE = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig())

        /** 四位玩家。 */
        val PLAYERS = List(4) { Uuid.fromLongs(1, it + 1L) }
    }
}
