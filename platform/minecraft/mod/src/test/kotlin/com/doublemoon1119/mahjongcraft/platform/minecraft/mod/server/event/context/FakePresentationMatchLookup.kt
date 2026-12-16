package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/** 測試用的 [PresentationMatchLookup]：測試直接決定每個場地目前的對局。 */
internal class FakePresentationMatchLookup : PresentationMatchLookup {
    /** 各場地目前的對局。 */
    private val games = ConcurrentHashMap<Uuid, Game>()

    /**
     * 讓場地開始 [matchId] 這一場的 [openingGeneration] 這個開局的 [roundSerial] 這一局。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 局（`TableState.roundSerial`）。
     * @return 場地目前的對局。
     */
    fun host(venueId: Uuid, matchId: Uuid = Uuid.random(), openingGeneration: Long = 0L, roundSerial: Int = 0): Game {
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(id = venueId, config = RiichiRuleConfig()).copy(roundSerial = roundSerial),
            flowConfig = GameFlowConfig(),
            matchId = matchId,
            openingGeneration = openingGeneration,
        )
        games[venueId] = game
        return game
    }

    /**
     * 讓場地不再有對局，例如對局已結束。
     *
     * @param venueId 場地。
     */
    fun remove(venueId: Uuid) {
        games.remove(venueId)
    }

    override fun currentGame(venueId: Uuid): Game? = games[venueId]
}
