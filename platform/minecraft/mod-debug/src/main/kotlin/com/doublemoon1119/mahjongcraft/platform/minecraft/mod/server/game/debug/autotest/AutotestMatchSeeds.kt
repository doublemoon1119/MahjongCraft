package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.MatchSeedSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugRandomness
import kotlin.uuid.Uuid

/**
 * 用戶端自動測試開局的種子：[DebugRandomness] 固定時依序取用，每次執行都打相同的牌局。沒有固定時不決定。
 *
 * - AI 起手有九種九牌時會直接流局，等不到要檢查的那一輪，所以選第一局沒有人起手么九牌太多的候選，見 [dealsQuietly]。
 * - 前 [MAX_ATTEMPTS] 個候選都不符合時（例如規則使用的牌種本來就大多是么九牌）使用第一個。
 * - 直接指定種子的開局不經過這裡。
 *
 * @property moduleOf 由房間取得規則模組。
 */
internal class AutotestMatchSeeds(private val moduleOf: (Room) -> MahjongRuleModule<*>) : MatchSeedSource {
    override fun seedFor(room: Room): MatchSeed? {
        val candidates = DebugRandomness.fixedStartSeeds() ?: return null
        val module = moduleOf(room)
        return candidates.take(MAX_ATTEMPTS).firstOrNull { dealsQuietly(it, module, room.playerIds.size) } ?: candidates.first()
    }

    companion object {
        /** 最多嘗試幾個候選。 */
        const val MAX_ATTEMPTS: Int = 100

        /** 起手的么九牌種類上限。加上第一張摸牌仍不到九種。 */
        const val MAX_TERMINAL_AND_HONOR_KINDS: Int = 7

        /**
         * 一個種子的第一局，每一家起手的么九牌是否都不超過 [MAX_TERMINAL_AND_HONOR_KINDS] 種。
         *
         * @param seed 種子。
         * @param module 規則模組。
         * @param playerCount 人數。
         * @return 都不超過時為 true。
         */
        fun dealsQuietly(seed: MatchSeed, module: MahjongRuleModule<*>, playerCount: Int): Boolean {
            val players = List(playerCount) { Uuid.fromLongs(0, it + 1L) }
            val dealt = GameInitializer.initialize(
                id = Uuid.NIL,
                playerIds = players,
                module = module,
                randomness = seed.roundRandomness(roundOrdinal = 0),
                seatOrder = players,
            )
            return dealt.tableState.players.all { player ->
                player.hand.tiles.map { it.tile }.filter { it.isTerminal || it.isHonor }.toSet().size <= MAX_TERMINAL_AND_HONOR_KINDS
            }
        }
    }
}
