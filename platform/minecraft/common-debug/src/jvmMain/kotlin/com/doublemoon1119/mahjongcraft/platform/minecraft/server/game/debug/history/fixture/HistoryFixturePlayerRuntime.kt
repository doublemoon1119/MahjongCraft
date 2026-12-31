package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowSession
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import kotlin.uuid.Uuid

/**
 * 部分座位記錄成真人玩家的無頭測試牌譜對局。
 *
 * - 以正式流程讓真人加入、準備並開局，開局記錄中這些座位因此是真人。
 * - 開局之後把真人的座位改由照腳本做決定的 AI 操作，再如同伺服器重新啟動後讀檔，從這個狀態繼續。已記錄的開局不變。
 *
 * @property scenario 規則與場長。
 * @property venueId 場地識別碼。
 * @property session 執行這一局的完整伺服器流程。
 * @property matchId 場次識別碼。
 */
internal class HistoryFixturePlayerRuntime private constructor(
    override val scenario: HeadlessHistoryScenario,
    override val venueId: Uuid,
    private val session: HeadlessFlowSession,
    private val matchId: Uuid,
) : HeadlessHistoryMatchRuntime {
    override val store: AuthoritativeStateStore get() = session.store

    override suspend fun matchId(): Uuid = matchId

    override suspend fun step(): Boolean = session.step(venueId)

    override suspend fun currentGame(): Game? = session.gameRepository.getGame(venueId)

    /** 建立對局的入口。 */
    companion object {
        /**
         * 建立一場已開局、可逐步推進的對局。
         *
         * @param fixture 測試牌譜，至少指定一位真人玩家。
         * @param registries 規則登記，AI 策略已換成腳本 AI。
         * @param decisionExecutor 呼叫腳本 AI 的執行器。
         * @param script 腳本進度，也提供每一局的骰子與牌山。
         * @param aiStrategyKey 腳本 AI 的 key。
         * @return 已開局的對局。
         */
        suspend fun create(
            fixture: HistoryFixture,
            registries: HeadlessFlowRegistries,
            decisionExecutor: AiDecisionExecutor,
            script: HistoryFixtureScript,
            aiStrategyKey: String,
        ): HistoryFixturePlayerRuntime {
            val ruleConfig = fixture.scenario.ruleConfig
            val winds = Wind.entries.take(ruleConfig.maxPlayers)
            require(fixture.players.isNotEmpty() && winds.containsAll(fixture.players.keys)) { "The players need seats of this rule" }
            val opening = session(registries = registries, decisionExecutor = decisionExecutor, script = script, loadsState = false)
            val ruleModuleId = registries.moduleRegistry.getModule(ruleConfig).id
            val config = GameConfig(
                ruleConfig = ruleConfig,
                flowConfig = GameFlowConfig(ruleDecision = registries.ruleDecisionResolverRegistry.findDefaultConfig(ruleModuleId, ruleConfig)),
            )
            val venueId = Uuid.random()
            val players = fixture.players.values.toList()
            val host = players.first()
            opening.createRoom(venueId, host, config).requireSuccess()
            players.drop(1).forEach { player ->
                opening.joinRoom(venueId, player).requireSuccess()
                opening.toggleReady(venueId, player).requireSuccess()
            }
            repeat(winds.size - players.size) { opening.addAiPlayer(venueId, host, aiStrategyKey).requireSuccess() }
            val aiPlayers = ArrayDeque(checkNotNull(opening.roomRepository.getRoom(venueId)).playerIds.filterNot(players::contains))
            opening.startGame(
                roomId = venueId,
                operatorId = host,
                matchSeed = fixture.matchSeed,
                seatOrder = winds.map { wind -> fixture.players[wind] ?: aiPlayers.removeFirst() },
            ).requireSuccess()
            val started = opening.store.snapshot()
            val scriptedGames = started.games.mapValues { (_, game) -> game.copy(aiPlayerStrategyKeys = game.aiPlayerStrategyKeys + players.associateWith { aiStrategyKey }) }
            val scripted = session(registries = registries, decisionExecutor = decisionExecutor, script = script, loadsState = true)
            scripted.installLoadedState(started.copy(games = scriptedGames))
            return HistoryFixturePlayerRuntime(
                scenario = fixture.scenario,
                venueId = venueId,
                session = scripted,
                matchId = scriptedGames.getValue(venueId).matchId,
            )
        }

        /**
         * 建立完整的伺服器流程與它自己的權威狀態。
         *
         * @param registries 規則登記。
         * @param decisionExecutor 呼叫 AI 策略的執行器。
         * @param script 每一局的骰子與牌山。
         * @param loadsState 是否從等待讀檔的階段開始。
         * @return 伺服器流程。
         */
        private fun session(
            registries: HeadlessFlowRegistries,
            decisionExecutor: AiDecisionExecutor,
            script: HistoryFixtureScript,
            loadsState: Boolean,
        ): HeadlessFlowSession = HeadlessFlowSession(
            registries = registries,
            store = AuthoritativeStateStore(
                historyRecordingEnabled = true,
                tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
                enforcesVenueWriteProofs = true,
                startsInitializing = loadsState,
            ),
            decisionExecutor = decisionExecutor,
            roundRandomnessSource = script,
        )

        /** 確認房間或開局的要求成功。 */
        private fun Outcome<*, *>.requireSuccess() {
            check(this is Outcome.Success) { "The history fixture could not start: $this" }
        }
    }
}
