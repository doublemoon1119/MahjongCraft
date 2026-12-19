package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateResultDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateResultKindDto
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證自動操作更新的判定：只有對應這次要求、明確接受，而且之後讀到的同一場牌局與接受的快照一致時才算開啟。 */
class AutotestAutomaticControlsTest {
    /** 測試用的牌局，本機玩家在座位 0，已開啟要求的項目。 */
    private val game: Game = Game(
        tableState = GameInitializer.initialize(
            id = Uuid.random(),
            playerIds = List(4) { Uuid.random() },
            module = RiichiRuleModule("test:riichi", RiichiRuleConfig()),
            randomness = testRoundRandomness(seed = 3),
        ).tableState,
        flowConfig = GameFlowConfig(),
    ).let { it.copy(enabledAutomaticControlIdsByPlayerId = mapOf(it.tableState.players[0].id to CONTROLS), automaticControlRevision = 1) }

    /** 本機玩家。 */
    private val playerId: Uuid = game.tableState.players[0].id

    /** 送出的要求。 */
    private val request = AutomaticControlUpdateRequestDto(
        requestId = "autotest-request",
        gameId = game.id.toString(),
        matchId = game.matchId.toString(),
        expectedRevision = 0,
        enabledControlIds = CONTROLS,
    )

    /** 伺服器接受時的回覆。 */
    private val accepted = AutomaticControlUpdateResultDto(
        requestId = request.requestId,
        gameId = request.gameId,
        result = AutomaticControlUpdateResultKindDto.ACCEPTED,
        snapshot = AutomaticControlSnapshotDto(
            gameId = request.gameId,
            matchId = request.matchId,
            ruleModuleId = "test:riichi",
            revision = 1,
            supportedControlIds = CONTROLS,
            enabledControlIds = CONTROLS,
            forcedControlIds = emptySet(),
        ),
    )

    /** 對應的接受回覆與一致的牌局算開啟。 */
    @Test
    fun `a correlated acceptance with a matching game is on`() {
        assertNull(AutotestServerTable.automaticControlsFailure(request, accepted, game, playerId))
    }

    /** 被拒絕時即使牌局剛好已有要求的項目也不算開啟。 */
    @Test
    fun `a rejection is not on even when the game has the controls`() {
        val rejected = accepted.copy(result = AutomaticControlUpdateResultKindDto.REJECTED)

        assertNotNull(AutotestServerTable.automaticControlsFailure(request, rejected, game, playerId))
    }

    /** 回覆屬於別的要求、要求被丟棄、快照屬於別的場次時不算開啟。 */
    @Test
    fun `an uncorrelated or missing reply is not on`() {
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, accepted.copy(requestId = "autotest-other"), game, playerId))
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, null, game, playerId))
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, accepted.copy(snapshot = accepted.snapshot?.copy(matchId = Uuid.random().toString())), game, playerId))
    }

    /** 之後讀到的牌局換成別場、回到房間、修訂號不同或玩家不在牌局中時不算開啟。 */
    @Test
    fun `a replaced, returned or diverged game is not on`() {
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, accepted, game.copy(matchId = Uuid.random()), playerId))
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, accepted, null, playerId))
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, accepted, game.copy(automaticControlRevision = 2), playerId))
        assertNotNull(AutotestServerTable.automaticControlsFailure(request, accepted, game, Uuid.random()))
    }

    private companion object {
        /** 要求開啟的項目。 */
        val CONTROLS = setOf("mahjongcraft:auto_tsumogiri", "mahjongcraft:auto_win", "mahjongcraft:decline_calls")
    }
}
