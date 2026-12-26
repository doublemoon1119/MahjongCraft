package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScopeImpl
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetPlayerDecisionOptionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.GameFlowTestServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.GameActionCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.MinecraftDecisionPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.MinecraftObserverDecisionPromptProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.PlayerDecisionPromptFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.MainOnlyDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionQuestion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 操作 HUD 的最終提交經過正式的提示驗證、命令建立與對局流程，驗證送出的決策在驗證之後換掉時不被採用。 */
class MahjongTableGameActionServiceTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /**
     * 立直在驗證之後、寫入之前換成同樣可以立直的新決策時：
     *
     * - 回覆過期，回覆沿用原提交的場地、決策鍵與提交識別碼。
     * - 對局停在換掉之後的樣子，沒有發布選牌結束，也沒有請求推進。
     */
    @Test
    fun `an action whose decision changes after validation is stale`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val selection = fixture.riichiSelection(gameId)
        var changed: Game? = null
        fixture.changeAfterPlatformReads(ACTION_READS) {
            // 換一張同牌面的摸牌：打新摸的牌仍然可以立直，但已是另一個決策。
            fixture.gameRepo.updateGame(gameId) { game ->
                val dealer = game!!.tableState.currentPlayer
                val redrawn = dealer.hand.copy(lastDrawn = FakeIdentifiedTileFactory.create(DRAWN_TILE))
                game.copy(tableState = game.tableState.copy(players = game.tableState.players.map { if (it.id == dealer.id) it.copy(hand = redrawn) else it })) to Unit
            }
            val game = assertNotNull(fixture.gameRepo.getGame(gameId))
            val resolved = assertNotNull(fixture.promptFactory.resolve(game, fixture.dealerId(gameId)))
            assertNotEquals(illegal = selection.decisionKey, actual = resolved.prompt.decisionKey)
            val riichi = assertNotNull(resolved.actions.firstOrNull { it.token == RIICHI_TOKEN })
            assertTrue(game.tableState.currentPlayer.hand.lastDrawn!!.id in riichi.tileSelectionRequirement!!.eligibleTileIds)
            changed = game
        }

        val reply = fixture.submit(gameId, selection)

        assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.STALE), reply)
        assertEquals(changed, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.tileSelectionEnded.isEmpty())
        assertTrue(fixture.advanced.isEmpty())
    }

    /**
     * 右鍵打牌帶著被點的牌所屬的場次：
     *
     * - 場地已換成別場時不執行，新的一場不變，也不請求推進。
     * - 場地仍是那一場時照常打出。
     */
    @Test
    fun `a hand tile interaction only discards in the tile's match`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val dealerId = fixture.dealerId(gameId)
        val original = assertNotNull(fixture.gameRepo.getGame(gameId))
        val drawnTileId = assertNotNull(original.tableState.currentPlayer.hand.lastDrawn).id
        fixture.gameRepo.updateGame(gameId) { original.copy(matchId = Uuid.random()) to Unit }
        val replaced = assertNotNull(fixture.gameRepo.getGame(gameId))

        fixture.click(gameId, drawnTileId, original.matchId)

        assertEquals(replaced, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.advanced.isEmpty())
        assertTrue(MinecraftPlayerFeedback.TableChanged in fixture.feedback, "feedback: ${fixture.feedback}")

        fixture.click(gameId, drawnTileId, replaced.matchId)

        assertNull(fixture.gameRepo.getGame(gameId)!!.tableState.players.first { it.id == dealerId }.hand.lastDrawn)
        assertEquals(listOf(gameId), fixture.advanced)
    }

    /**
     * 開始多選帶著提示所屬的決策與決策鍵交給呈現：
     *
     * - 交給呈現的決策與提示的決策相同，呈現可以據此略過已過期的開始。
     * - 連線在交給呈現前被新的連線取代時不交，舊連線晚到的開始不替新連線裝面板。
     */
    @Test
    fun `beginning a tile selection hands over the prompted decision`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createStartedGame()
        fixture.openWindow(gameId, RuleSubmission.TILES, maxCount = 2)
        val resolved = assertNotNull(fixture.promptFactory.resolve(fixture.gameRepo.getGame(gameId)!!, fixture.dealerId(gameId)))
        val begin = selection(gameId, resolved.prompt.decisionKey, PlayerDecisionSelectionKindDto.BEGIN_TILE_SELECTION, token = null, tileIds = emptyList())

        fixture.begin(gameId, begin, beforeDrain = { runBlocking { fixture.reconnect(gameId) } })

        assertTrue(fixture.tileSelectionStarted.isEmpty(), "started: ${fixture.tileSelectionStarted}")

        fixture.begin(gameId, begin)

        assertEquals(listOf(resolved.decision to resolved.prompt.decisionKey), fixture.tileSelectionStarted)
    }

    /**
     * 點牌帶著點擊時的提示決策鍵，只對那個決策捨牌：
     *
     * - 鍵是較早的決策、或客戶端沒有提示（空字串）而現在輪到自己時不捨牌，回報局面已改變。
     * - 鍵與目前的提示相同時捨牌。
     */
    @Test
    fun `a tile click only discards for the decision it was made in`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val game = assertNotNull(fixture.gameRepo.getGame(gameId))
        val drawnTileId = assertNotNull(game.tableState.currentPlayer.hand.lastDrawn).id

        fixture.click(gameId, drawnTileId, game.matchId, decisionKey = "older-decision")
        fixture.click(gameId, drawnTileId, game.matchId, decisionKey = "")

        assertEquals(game, fixture.gameRepo.getGame(gameId))
        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.TableChanged, MinecraftPlayerFeedback.TableChanged), fixture.feedback)
        assertTrue(fixture.advanced.isEmpty())

        fixture.click(gameId, drawnTileId, game.matchId)

        val dealerId = game.tableState.currentPlayer.id
        assertNull(fixture.gameRepo.getGame(gameId)!!.tableState.players.first { it.id == dealerId }.hand.lastDrawn)
        assertEquals(listOf(gameId), fixture.advanced)
    }

    /** 沒有輪到的玩家在沒有提示時點自己的牌：不派送捨牌，回報不是你的回合，之後輪到時也不會因這次點擊捨牌。 */
    @Test
    fun `a tile click without a prompt is never dispatched`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val game = assertNotNull(fixture.gameRepo.getGame(gameId))
        val waiting = game.tableState.players.first { it.id != game.tableState.currentPlayer.id }
        assertNull(fixture.promptFactory.resolve(game, waiting.id), "The waiting player has no prompt")
        fixture.onBusyCheck = { error("A click without a prompt reached the coordinator") }

        fixture.click(gameId, waiting.hand.standingTiles.first().id, game.matchId, decisionKey = "", playerId = waiting.id)

        assertEquals(game, fixture.gameRepo.getGame(gameId))
        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.NotYourTurn), fixture.feedback)
        assertTrue(fixture.advanced.isEmpty())
    }

    /** 點牌驗證決策鍵之後、寫入之前決策換掉時不捨牌，回報局面已改變，對局停在換掉之後的樣子。 */
    @Test
    fun `a tile click whose decision changes before the write does not discard`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val game = assertNotNull(fixture.gameRepo.getGame(gameId))
        val drawnTileId = assertNotNull(game.tableState.currentPlayer.hand.lastDrawn).id
        val key = fixture.currentKey(gameId)
        var changed: Game? = null
        fixture.onBusyCheck = {
            if (changed == null) {
                runBlocking {
                    // 換一張同牌面的摸牌：仍輪到莊家，但已是另一個決策，原本點的牌也不在手上。
                    fixture.gameRepo.updateGame(gameId) { current ->
                        val dealer = current!!.tableState.currentPlayer
                        val redrawn = dealer.hand.copy(lastDrawn = FakeIdentifiedTileFactory.create(DRAWN_TILE))
                        current.copy(tableState = current.tableState.copy(players = current.tableState.players.map { if (it.id == dealer.id) it.copy(hand = redrawn) else it })) to Unit
                    }
                    changed = fixture.gameRepo.getGame(gameId)
                }
            }
        }

        fixture.click(gameId, drawnTileId, game.matchId, decisionKey = key)

        assertEquals(changed, fixture.gameRepo.getGame(gameId))
        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.TableChanged), fixture.feedback)
        assertTrue(fixture.advanced.isEmpty())
    }

    /** 點牌的連線在處理前被新的連線取代時不捨牌，也不把回饋送到新連線。 */
    @Test
    fun `a tile click from a replaced connection does not discard`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val game = assertNotNull(fixture.gameRepo.getGame(gameId))
        val drawnTileId = assertNotNull(game.tableState.currentPlayer.hand.lastDrawn).id

        fixture.click(gameId, drawnTileId, game.matchId, beforeDrain = { runBlocking { fixture.reconnect(gameId) } })
        fixture.click(gameId, Uuid.random(), Uuid.random(), beforeDrain = { runBlocking { fixture.reconnect(gameId) } })

        assertEquals(game, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.feedback.isEmpty(), "feedback: ${fixture.feedback}")
        assertTrue(fixture.advanced.isEmpty())
    }

    /**
     * 經選牌確認面板送出時，面板必須屬於提示的場次：
     *
     * - 面板屬於別的場次或場次無法解析時回覆拒絕（讓客戶端解除提交鎖），對局不變，沒有發布選牌結束，也沒有請求推進。
     * - 之後以這一場的面板送出同一個選擇時照常採用。
     */
    @Test
    fun `a panel submission only applies in the panel's match`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val game = assertNotNull(fixture.gameRepo.getGame(gameId))
        val selection = fixture.riichiSelection(gameId)

        val stale = selection.copy(panelMatchId = Uuid.random().toString())
        assertEquals(stale.replyOf(PlayerDecisionSubmissionResultKindDto.REJECTED), fixture.submit(gameId, stale))
        val malformed = selection.copy(panelMatchId = "not-a-match")
        assertEquals(malformed.replyOf(PlayerDecisionSubmissionResultKindDto.REJECTED), fixture.submit(gameId, malformed))
        assertEquals(game, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.tileSelectionEnded.isEmpty())
        assertTrue(fixture.advanced.isEmpty())

        val current = selection.copy(panelMatchId = game.matchId.toString())
        assertEquals(current.replyOf(PlayerDecisionSubmissionResultKindDto.ACCEPTED), fixture.submit(gameId, current), "feedback: ${fixture.feedback}")
        assertEquals(listOf(gameId), fixture.advanced)
    }

    /** 決策提示的投影只替對局正在等的決策產生提示，同一位玩家的其他決策沒有提示。 */
    @Test
    fun `the decision prompt projection only covers the current decision`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val game = assertNotNull(fixture.gameRepo.getGame(gameId))
        val dealerId = fixture.dealerId(gameId)
        val resolved = assertNotNull(fixture.promptFactory.resolve(game, dealerId))
        val projector = MinecraftObserverDecisionPromptProjector(fixture.promptFactory)

        assertEquals(MinecraftDecisionPrompt(resolved.prompt), projector.project(game, dealerId, resolved.decision))
        assertNull(projector.project(game, dealerId, resolved.decision.copy(occasionId = Uuid.random())))
        assertNull(projector.project(game, Uuid.random(), resolved.decision))
    }

    /** 對照：決策沒有換掉時，同一筆立直被採用、發布選牌結束並請求一次推進。 */
    @Test
    fun `an action whose decision stays is accepted`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val selection = fixture.riichiSelection(gameId)
        val dealerId = fixture.dealerId(gameId)
        val matchId = fixture.gameRepo.getGame(gameId)!!.matchId
        fixture.changeAfterPlatformReads(ACTION_READS) {}

        val reply = fixture.submit(gameId, selection)

        assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.ACCEPTED), reply, "feedback: ${fixture.feedback}")
        assertNull(fixture.gameRepo.getGame(gameId)!!.tableState.players.first { it.id == dealerId }.hand.lastDrawn)
        assertEquals(listOf(Triple(gameId, matchId, dealerId)), fixture.tileSelectionEnded)
        assertEquals(listOf(selection.decisionKey), fixture.tileSelectionEndedKeys)
        assertEquals(listOf(gameId), fixture.advanced)
    }

    /** 世界暫停時拒絕操作並提示稍後再試：對局不變，也不請求推進。 */
    @Test
    fun `an action while the world is paused is rejected`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val selection = fixture.riichiSelection(gameId)
        val before = fixture.gameRepo.getGame(gameId)
        fixture.admitted = false

        val reply = fixture.submit(gameId, selection)

        assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.REJECTED), reply)
        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.WorldPaused), fixture.feedback)
        assertEquals(before, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.advanced.isEmpty())
    }

    /** 命令送進協調器之後、寫入之前世界暫停時，寫入沒有發生；同樣拒絕並提示稍後再試，不請求推進。 */
    @Test
    fun `an action held before its write is rejected`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val selection = fixture.riichiSelection(gameId)
        val before = fixture.gameRepo.getGame(gameId)
        fixture.onBusyCheck = { fixture.admitted = false }

        val reply = fixture.submit(gameId, selection)

        assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.REJECTED), reply)
        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.WorldPaused), fixture.feedback)
        assertEquals(before, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.advanced.isEmpty())
        assertTrue(fixture.tileSelectionEnded.isEmpty())
    }

    /** 命令被採用、發布呈現之後世界暫停時，仍回覆已接受並請求一次推進；推進等到再次准許。 */
    @Test
    fun `an action paused after adoption stays accepted`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val selection = fixture.riichiSelection(gameId)
        val dealerId = fixture.dealerId(gameId)
        fixture.presentationPublisher.onPresented = { _, _ -> fixture.admitted = false }

        val reply = fixture.submit(gameId, selection)

        assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.ACCEPTED), reply, "feedback: ${fixture.feedback}")
        assertNull(fixture.gameRepo.getGame(gameId)!!.tableState.players.first { it.id == dealerId }.hand.lastDrawn)
        assertEquals(listOf(gameId), fixture.advanced)
        assertFalse(fixture.admitted, "The pause happened after the command was adopted")
    }

    /** 命令送進協調器之後決策換掉、接著世界暫停而擋下寫入時，以過期為準回覆，對局停在換掉之後的樣子。 */
    @Test
    fun `a held action whose decision changed is stale`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createOwnTurnGame()
        val selection = fixture.riichiSelection(gameId)
        var changed: Game? = null
        fixture.onBusyCheck = {
            if (changed == null) {
                runBlocking {
                    fixture.gameRepo.updateGame(gameId) { game ->
                        val dealer = game!!.tableState.currentPlayer
                        val redrawn = dealer.hand.copy(lastDrawn = FakeIdentifiedTileFactory.create(DRAWN_TILE))
                        game.copy(tableState = game.tableState.copy(players = game.tableState.players.map { if (it.id == dealer.id) it.copy(hand = redrawn) else it })) to Unit
                    }
                    changed = fixture.gameRepo.getGame(gameId)
                }
                fixture.admitted = false
            }
        }

        val reply = fixture.submit(gameId, selection)

        assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.STALE), reply)
        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.TableChanged), fixture.feedback)
        assertEquals(changed, fixture.gameRepo.getGame(gameId))
        assertTrue(fixture.advanced.isEmpty())
    }

    /**
     * 規則選擇的三種提交都送到提示所屬的視窗，並附上提示所屬的決策：
     *
     * - 視窗沒有換掉時被採用，視窗關閉；選牌提交另發布選牌結束。
     * - 驗證之後換成同一步驟的新視窗時回覆過期，對局停在換掉之後的樣子，沒有發布選牌結束。
     */
    @Test
    fun `rule decision submissions go to the prompted window`() = runBlocking {
        RuleSubmission.entries.forEach { submission ->
            listOf(false, true).forEach { replaced ->
                val context = "$submission replaced=$replaced"
                val fixture = Fixture(resolverRegistry = RuleDecisionResolverRegistry().apply { register(ClosingResolver) })
                val gameId = fixture.createStartedGame()
                val matchId = fixture.gameRepo.getGame(gameId)!!.matchId
                val window = fixture.openWindow(gameId, submission)
                val selection = fixture.ruleSelection(gameId, submission, window)
                var changed: Game? = null
                fixture.changeAfterPlatformReads(RULE_DECISION_READS) {
                    if (replaced) {
                        fixture.gameRepo.updateGame(gameId) { game -> game!!.copy(pendingRuleDecision = window.copy(id = Uuid.random())) to Unit }
                        changed = fixture.gameRepo.getGame(gameId)
                    }
                }

                val reply = fixture.submit(gameId, selection)

                if (replaced) {
                    assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.STALE), reply, context)
                    assertEquals(changed, fixture.gameRepo.getGame(gameId), context)
                    assertTrue(fixture.tileSelectionEnded.isEmpty(), context)
                } else {
                    assertEquals(selection.replyOf(PlayerDecisionSubmissionResultKindDto.ACCEPTED), reply, "$context feedback: ${fixture.feedback}")
                    assertNull(fixture.gameRepo.getGame(gameId)!!.pendingRuleDecision, context)
                    val expectedEnded = if (submission == RuleSubmission.TILES) listOf(Triple(gameId, matchId, fixture.dealerId(gameId))) else emptyList()
                    assertEquals(expectedEnded, fixture.tileSelectionEnded, context)
                }
            }
        }
    }

    /** 以指令回答規則選擇時，三種輸入都送到目前的視窗並關閉它，選牌另發布選牌結束，不另外回覆玩家。 */
    @Test
    fun `a command answers the open rule decision`() = runBlocking {
        RuleSubmission.entries.forEach { submission ->
            val fixture = Fixture(resolverRegistry = RuleDecisionResolverRegistry().apply { register(ClosingResolver) })
            val gameId = fixture.createStartedGame()
            val matchId = fixture.gameRepo.getGame(gameId)!!.matchId
            fixture.openWindow(gameId, submission)
            val key = fixture.currentKey(gameId)

            fixture.decide(gameId, listOf(fixture.commandToken(gameId, submission)))

            assertNull(fixture.gameRepo.getGame(gameId)!!.pendingRuleDecision, "$submission feedback: ${fixture.feedback}")
            assertEquals(emptyList(), fixture.feedback, "$submission")
            val isTiles = submission == RuleSubmission.TILES
            assertEquals(if (isTiles) listOf(Triple(gameId, matchId, fixture.dealerId(gameId))) else emptyList(), fixture.tileSelectionEnded, "$submission")
            assertEquals(if (isTiles) listOf(key) else emptyList(), fixture.tileSelectionEndedKeys, "$submission")
        }
    }

    /** 以指令回答規則選擇的內容不符合時只說明原因，視窗不變。 */
    @Test
    fun `a command that does not match the rule decision submits nothing`() = runBlocking {
        val expected = mapOf(
            RuleSubmission.CONFIRM to RuleDecisionInputProblem.ConfirmationOnly,
            RuleSubmission.CHOICE to RuleDecisionInputProblem.UnknownOption(WRONG_TOKEN),
            RuleSubmission.TILES to RuleDecisionInputProblem.TileNotSelectable(WRONG_TOKEN),
        )
        expected.forEach { (submission, problem) ->
            val fixture = Fixture(resolverRegistry = RuleDecisionResolverRegistry().apply { register(ClosingResolver) })
            val gameId = fixture.createStartedGame()
            fixture.openWindow(gameId, submission)
            val before = fixture.gameRepo.getGame(gameId)

            fixture.decide(gameId, listOf(WRONG_TOKEN))

            assertEquals(before, fixture.gameRepo.getGame(gameId), "$submission")
            assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.RuleDecisionInputRejected(problem)), fixture.feedback, "$submission")
        }
    }

    /** 沒有等玩家回答的規則選擇時，指令說明原因，對局不變：對局沒有選擇，或只等別的玩家回答。 */
    @Test
    fun `a command without an open rule decision says so`() = runBlocking {
        listOf(false, true).forEach { waitsForOther ->
            val fixture = Fixture(resolverRegistry = RuleDecisionResolverRegistry().apply { register(ClosingResolver) })
            val gameId = fixture.createStartedGame()
            if (waitsForOther) {
                val window = fixture.openWindow(gameId, RuleSubmission.CONFIRM)
                val otherId = fixture.gameRepo.getGame(gameId)!!.tableState.players.first { it.id != fixture.dealerId(gameId) }.id
                val step = window.step.copy(inputSpecsByPlayerId = mapOf(otherId to RuleDecisionInputSpec.Confirmation))
                fixture.gameRepo.updateGame(gameId) { game -> game!!.copy(pendingRuleDecision = window.copy(step = step)) to Unit }
            }
            val before = fixture.gameRepo.getGame(gameId)

            fixture.decide(gameId, listOf("confirm"))

            assertEquals(before, fixture.gameRepo.getGame(gameId), "waitsForOther=$waitsForOther")
            assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.NoOpenRuleDecision), fixture.feedback, "waitsForOther=$waitsForOther")
        }
    }

    /** 查詢手牌時一併列出規則目前的選擇，沒有選擇時不列出。 */
    @Test
    fun `showing the hand includes the open rule decision`() = runBlocking {
        val fixture = Fixture()
        val gameId = fixture.createStartedGame()

        fixture.showHand(gameId)
        fixture.openWindow(gameId, RuleSubmission.TILES, maxCount = 2)
        fixture.showHand(gameId)

        val (without, with) = fixture.feedback.map { (it as MinecraftPlayerFeedback.ShowHand).ruleDecision }
        assertNull(without)
        val question = assertNotNull(with) as RuleDecisionQuestion.TileSelection
        assertEquals("test:pick", question.stepId)
        assertEquals(listOf(1, 2, 2), listOf(question.minCount, question.maxCount, question.tiles.size))
    }

    /**
     * 以原提交的識別欄位組成預期的回覆。
     *
     * @param result 預期的結果。
     * @return 預期的回覆。
     */
    private fun PlayerDecisionSelectionDto.replyOf(result: PlayerDecisionSubmissionResultKindDto) = PlayerDecisionSubmissionResultDto(gameId, decisionKey, submissionId, result)

    /** 規則選擇的三種最終提交。 */
    private enum class RuleSubmission { CONFIRM, CHOICE, TILES }

    /**
     * 正式的對局流程加上被測的操作服務。
     *
     * - 服務讀對局時經過 [platformReads]：記下讀了幾次，並在指定的那一次讀完之後改變對局。
     * - 協調器收到命令時先查呈現是否忙碌（[onBusyCheck]），藉此記下命令送進協調器時服務讀過幾次對局。
     *
     * @param resolverRegistry 規則選擇的解析器登記。
     */
    private inner class Fixture(
        resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    ) : GameFlowTestServices(resolverRegistry = resolverRegistry) {
        /** 排隊執行的主執行緒。 */
        val main = QueuedDispatcher()

        /** 服務讀對局時經過的倉庫。 */
        val platformReads = CountingGameRepository(gameRepo)

        /** 改變對局之後，命令第一次送進協調器時服務已讀過對局的次數。還沒送進時為 null。 */
        private var platformReadsAtCoordinator: Int? = null

        /** 依發布順序記錄的選牌結束：場地、場次與玩家。 */
        val tileSelectionEnded = mutableListOf<Triple<Uuid, Uuid, Uuid>>()

        /** 依發布順序記錄的選牌結束所帶的決策鍵。 */
        val tileSelectionEndedKeys = mutableListOf<String>()

        /** 依發布順序記錄的選牌開始：提示所屬的決策與決策鍵。 */
        val tileSelectionStarted = mutableListOf<Pair<PlayerDecisionIdentity, String>>()

        /** 依請求順序記錄的推進。 */
        val advanced = mutableListOf<Uuid>()

        /** 依發布順序記錄的玩家提示。 */
        val feedback = mutableListOf<MinecraftPlayerFeedback>()

        /** 服務看到的遊戲推進准許。 */
        var admitted = true

        /** 背景工作未處理的失敗。 */
        val failures = mutableListOf<Throwable>()

        /** 已發布、就緒的存檔。 */
        private val runtime = WorldRuntimeTestSupport.runtime()

        /** 玩家所在場地。 */
        private val membership = PlayerMembershipRepositoryImpl()

        /** 牌面可見性。 */
        private val visibility = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)

        /** 合法動作的候選。 */
        private val candidateResolver = GameActionCandidateResolver(
            authority = testServerSessionAuthority(store = AuthoritativeStateStore(), memberships = membership, games = gameRepo),
            moduleRegistry = moduleRegistry,
            getPlayerDecisionOptions = GetPlayerDecisionOptionsUseCase(gameRepo, AutomaticDecisionEvaluator(moduleRegistry, visibility)),
            visibilityPolicy = visibility,
        )

        /** 產生玩家看到的提示。 */
        val promptFactory = PlayerDecisionPromptFactory(
            candidateResolver = candidateResolver,
            moduleRegistry = moduleRegistry,
            tileAssetRegistry = MinecraftTileAssetRegistryImpl(),
            analysisDtoMapper = ReadinessAnalysisDtoMapper(),
            aiDisplayNames = ServerAiPlayerDisplayNameResolver { emptyMap() },
            visibilityPolicy = visibility,
        )

        /** 背景工作直接執行，只有主執行緒排隊。 */
        private val scope = AppCoroutineScopeImpl(
            dispatchers = UnconfinedWithMain(main),
            exceptionHandler = CoroutineExceptionHandler { _, failure -> failures += failure },
        )

        /** 被測的服務。 */
        val service = MahjongTableGameActionService(
            scope = scope,
            authority = testServerSessionAuthority(store = AuthoritativeStateStore(), memberships = membership, games = platformReads),
            gameFlowCoordinator = coordinator,
            advanceManager = AutomatedAdvanceManager(
                scope = scope,
                dispatcher = Dispatchers.Unconfined,
                advanceOnce = { gameId, _ ->
                    advanced += gameId
                    null
                },
                failureReporter = { _, failure -> failures += failure },
            ),
            candidateResolver = candidateResolver,
            feedbackPublisher = object : MinecraftPlayerFeedbackPublisher {
                override fun publish(playerId: Uuid, feedback: MinecraftPlayerFeedback) {
                    this@Fixture.feedback += feedback
                }
            },
            busyTracker = TablePresentationBusyTracker(StorePresentationMatchLookup(store), TableLocationRegistry()).apply { markSeeded() },
            promptFactory = promptFactory,
            presentationPublisher = object : GamePresentationPublisher by FakeGamePresentationPublisher() {
                override fun publishTileSelectionStarted(gameId: Uuid, playerId: Uuid, decision: PlayerDecisionIdentity, decisionKey: String) {
                    tileSelectionStarted += decision to decisionKey
                }

                override fun publishTileSelectionEnded(gameId: Uuid, playerId: Uuid, decision: PlayerDecisionIdentity, decisionKey: String) {
                    tileSelectionEnded += Triple(gameId, decision.matchId, playerId)
                    tileSelectionEndedKeys += decisionKey
                }
            },
            actionContextResolver = PlayerActionContextResolver(),
            actionCommandMapper = GameActionCommandMapper(ExtensionGameActionCommandFactoryRegistry().apply { RiichiMahjongExtension.registerGameActionCommandFactories(this) }),
            moduleRegistry = moduleRegistry,
            json = bundledNetworkJson(),
            failurePolicy = ExtensionFailurePolicy.Default,
            dataStatus = MahjongDataStatus(),
            visibilityPolicy = visibility,
            replyGate = WorldReplyGate(
                source = WorldScopeSource(runtime.server).also { it.bindRuntime(runtime) },
                holder = WorldRuntimeHolder().also { it.publish(runtime) },
                dispatchers = MainOnlyDispatchers(main),
            ),
            gameplayAdmission = object : GameplayAdmission {
                override fun isOpen(): Boolean = admitted

                override suspend fun awaitOpen() = check(admitted) { "The service never waits for admission" }
            },
            immediateFeedback = { _, _, feedback -> this@Fixture.feedback += feedback },
        )

        /**
         * 建立一場已開局、還沒有人摸牌的真人對局，並讓 [dealerId] 坐在這個場地。
         *
         * @return 場地。
         */
        suspend fun createStartedGame(): Uuid {
            val config = RiichiRuleConfig()
            val module = moduleRegistry.getModule(config)
            val gameId = Uuid.random()
            val result = GameInitializer.initialize(id = gameId, playerIds = List(4) { Uuid.random() }, module = module, randomness = testRoundRandomness())
            gameRepo.setTableState(result.initializeRuleComponents(module.id, bundledCoreExtensionRegistries().componentRegistry, random = testRoundRandomness().components).tableState)
            gameRepo.updateGame(gameId) { game -> game!!.copy(matchSeed = testMatchSeed(0)) to Unit }
            membership.claim(dealerId(gameId), gameId)
            return gameId
        }

        /**
         * 建立輪到莊家打牌的對局：手上 1112345678999m 聽任一張萬子，剛摸到 [DRAWN_TILE]，打出它就能立直。
         *
         * @return 場地。
         */
        suspend fun createOwnTurnGame(): Uuid {
            val gameId = createStartedGame()
            coordinator.dispatch(gameId, dealerId(gameId), GameCommand.Draw)
            gameRepo.updateGame(gameId) { game ->
                val state = game!!.tableState
                val dealerId = state.currentPlayer.id
                val hand = FakeHandFactory.create(tiles = TENPAI_TILES, lastDrawn = DRAWN_TILE)
                game.copy(tableState = state.copy(players = state.players.map { if (it.id == dealerId) it.copy(hand = hand) else it })) to Unit
            }
            return gameId
        }

        /**
         * 開啟只等莊家做 [submission] 這種輸入的開局規則選擇，思考時間沿用一般操作的時間。
         *
         * @param gameId 場地。
         * @param submission 提交的種類。
         * @param maxCount 選牌時最多可選幾張。
         * @return 開啟的視窗。
         */
        suspend fun openWindow(gameId: Uuid, submission: RuleSubmission, maxCount: Int = 1): PendingRuleDecision = gameRepo.updateGame(gameId) { game ->
            val dealer = game!!.tableState.currentPlayer
            val spec = when (submission) {
                RuleSubmission.CONFIRM -> RuleDecisionInputSpec.Confirmation
                RuleSubmission.CHOICE -> RuleDecisionInputSpec.SingleChoice(optionIds = listOf(ACCEPT_OPTION, DECLINE_OPTION))
                RuleSubmission.TILES -> RuleDecisionInputSpec.TileSelection(
                    eligibleTileIds = dealer.hand.standingTiles.take(maxCount).map { it.id }.toSet(),
                    minCount = 1,
                    maxCount = maxCount,
                )
            }
            val window = PendingRuleDecision(
                id = Uuid.random(),
                timing = RuleDecisionTiming.ROUND_START,
                step = RuleDecisionStep(
                    stepId = "test:pick",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(dealer.id to spec),
                    timeSource = RuleDecisionTimeSource.ACTION_TIME,
                ),
            )
            game.copy(pendingRuleDecision = window) to window
        }

        /**
         * 莊家照目前的提示送出打 [DRAWN_TILE] 立直。
         *
         * @param gameId 場地。
         * @return 送出的選擇。
         */
        suspend fun riichiSelection(gameId: Uuid): PlayerDecisionSelectionDto {
            val game = gameRepo.getGame(gameId)!!
            val prompt = promptFactory.resolve(game, dealerId(gameId))!!.prompt
            assertNotNull(prompt.actions.firstOrNull { it.token == RIICHI_TOKEN })
            val drawnId = game.tableState.currentPlayer.hand.lastDrawn!!.id
            return selection(gameId, prompt.decisionKey, PlayerDecisionSelectionKindDto.ACTION, RIICHI_TOKEN, listOf(drawnId))
        }

        /**
         * 莊家照目前的提示送出 [submission]。
         *
         * @param gameId 場地。
         * @param submission 提交的種類。
         * @param window 提示所屬的視窗。
         * @return 送出的選擇。
         */
        suspend fun ruleSelection(gameId: Uuid, submission: RuleSubmission, window: PendingRuleDecision): PlayerDecisionSelectionDto {
            val prompt = promptFactory.resolve(gameRepo.getGame(gameId)!!, dealerId(gameId))!!.prompt
            return when (submission) {
                RuleSubmission.CONFIRM -> selection(gameId, prompt.decisionKey, PlayerDecisionSelectionKindDto.DECISION_CONFIRM, token = null, tileIds = emptyList())
                RuleSubmission.CHOICE -> selection(gameId, prompt.decisionKey, PlayerDecisionSelectionKindDto.DECISION_CHOICE, token = ACCEPT_OPTION, tileIds = emptyList())
                RuleSubmission.TILES -> {
                    val spec = window.step.inputSpecsByPlayerId.values.single() as RuleDecisionInputSpec.TileSelection
                    selection(gameId, prompt.decisionKey, PlayerDecisionSelectionKindDto.DECISION_TILES, token = null, tileIds = spec.eligibleTileIds.toList())
                }
            }
        }

        /**
         * 服務第 [count] 次讀對局之後執行 [block]，之後命令送進協調器時記下服務已讀過幾次對局。
         *
         * @param count 改變之前服務讀對局的次數。
         * @param block 改變對局的內容。
         */
        fun changeAfterPlatformReads(count: Int, block: suspend () -> Unit) {
            expectedPlatformReads = count
            platformReads.afterRead(count) {
                block()
                onBusyCheck = {
                    if (platformReadsAtCoordinator == null) platformReadsAtCoordinator = platformReads.reads
                }
            }
        }

        /** [changeAfterPlatformReads] 指定的次數。 */
        private var expectedPlatformReads: Int? = null

        /**
         * 莊家以連線中的玩家送出 [selection]，跑完背景與主執行緒上的工作，直到收到回覆。
         *
         * 提交必須在改變對局之後送進協調器，而且服務在那之前剛好讀了 [changeAfterPlatformReads] 指定的次數，
         * 不在服務自己的檢查就提早回覆。
         *
         * @param gameId 場地。
         * @param selection 送出的選擇。
         * @return 收到的唯一一筆回覆。
         */
        suspend fun submit(gameId: Uuid, selection: PlayerDecisionSelectionDto): PlayerDecisionSubmissionResultDto {
            val player = WorldRuntimeTestSupport.player(dealerId(gameId), runtime.server).also { WorldRuntimeTestSupport.connect(it, runtime.server) }
            transport.sent.clear()
            service.select(player, selection)
            while (transport.sent.isEmpty()) {
                assertTrue(main.tasks.isNotEmpty(), "the submission stopped before replying")
                main.drain()
            }
            main.drain()
            assertTrue(failures.isEmpty(), "background failures: $failures")
            assertEquals(expectedPlatformReads, platformReadsAtCoordinator, "platform reads before the command reached the coordinator")
            val (recipient, channelId, payload) = transport.sent.single()
            assertEquals(player, recipient)
            assertEquals(MahjongChannels.decisionSubmissionResult.channelId, channelId)
            return bundledNetworkJson().decodeFromString(PlayerDecisionSubmissionResultDto.serializer(), payload)
        }

        /**
         * 莊家以指令回答規則選擇，跑完背景與主執行緒上的工作。
         *
         * @param gameId 場地。
         * @param tokens 指令輸入的文字。
         */
        suspend fun decide(gameId: Uuid, tokens: List<String>) = asDealer(gameId) { service.decide(it, tokens) }

        /**
         * 莊家以指令查詢手牌，跑完背景與主執行緒上的工作。
         *
         * @param gameId 場地。
         */
        suspend fun showHand(gameId: Uuid) = asDealer(gameId) { service.showHand(it) }

        /**
         * 以連線中的莊家執行 [action]，跑完背景與主執行緒上的工作。
         *
         * @param gameId 場地。
         * @param action 莊家的操作。
         */
        private suspend fun asDealer(gameId: Uuid, action: (ServerPlayer) -> Unit) {
            action(WorldRuntimeTestSupport.player(dealerId(gameId), runtime.server).also { WorldRuntimeTestSupport.connect(it, runtime.server) })
            main.drain()
            assertTrue(failures.isEmpty(), "background failures: $failures")
        }

        /**
         * 莊家目前的選擇中，符合 [submission] 的指令文字。
         *
         * @param gameId 場地。
         * @param submission 提交的種類。
         * @return 補全會列出的第一項。
         */
        suspend fun commandToken(gameId: Uuid, submission: RuleSubmission): String {
            val open = assertNotNull(candidateResolver.resolveRuleDecision(gameRepo.getGame(gameId)!!, dealerId(gameId)))
            return when (submission) {
                RuleSubmission.CONFIRM -> RuleDecisionQuestion.Confirmation.TOKEN
                RuleSubmission.CHOICE -> open.options.first().token
                RuleSubmission.TILES -> open.tiles.first().token
            }
        }

        /**
         * 莊家以連線中的玩家送出開始多選，跑完背景與主執行緒上的工作。開始多選沒有回覆。
         *
         * @param gameId 場地。
         * @param selection 開始多選的請求。
         * @param beforeDrain 送出之後、跑工作之前執行，例如換掉連線。
         */
        suspend fun begin(gameId: Uuid, selection: PlayerDecisionSelectionDto, beforeDrain: () -> Unit = {}) {
            val player = WorldRuntimeTestSupport.player(dealerId(gameId), runtime.server).also { WorldRuntimeTestSupport.connect(it, runtime.server) }
            service.select(player, selection)
            beforeDrain()
            main.drain()
            assertTrue(failures.isEmpty(), "background failures: $failures")
        }

        /**
         * 莊家以連線中的玩家右鍵一張手牌，跑完背景與主執行緒上的工作。
         *
         * @param gameId 場地。
         * @param tileId 被點的牌。
         * @param matchId 被點的牌所屬的場次。
         * @param decisionKey 點擊時客戶端的提示決策鍵。預設為莊家目前的提示。
         * @param playerId 點牌的玩家。預設為莊家。
         * @param beforeDrain 送出之後、跑工作之前執行，例如換掉連線。
         */
        suspend fun click(
            gameId: Uuid,
            tileId: Uuid,
            matchId: Uuid,
            decisionKey: String? = null,
            playerId: Uuid? = null,
            beforeDrain: (ServerPlayer) -> Unit = {},
        ) {
            val key = decisionKey ?: currentKey(gameId)
            val player = WorldRuntimeTestSupport.player(playerId ?: dealerId(gameId), runtime.server).also { WorldRuntimeTestSupport.connect(it, runtime.server) }
            service.discardClickedTile(player, gameId, matchId, tileId, key)
            beforeDrain(player)
            main.drain()
            assertTrue(failures.isEmpty(), "background failures: $failures")
        }

        /**
         * 莊家目前的提示決策鍵。沒有提示時為空字串。
         *
         * @param gameId 場地。
         * @return 決策鍵。
         */
        suspend fun currentKey(gameId: Uuid): String = promptFactory.resolve(gameRepo.getGame(gameId)!!, dealerId(gameId))?.prompt?.decisionKey.orEmpty()

        /**
         * 以新的連線取代莊家目前的連線。
         *
         * @param gameId 場地。
         */
        suspend fun reconnect(gameId: Uuid) {
            val player = WorldRuntimeTestSupport.player(dealerId(gameId), runtime.server)
            WorldRuntimeTestSupport.connect(player, runtime.server)
        }

        /**
         * 莊家。
         *
         * @param gameId 場地。
         * @return 莊家的識別碼。
         */
        suspend fun dealerId(gameId: Uuid): Uuid = gameRepo.getGame(gameId)!!.tableState.currentPlayer.id
    }

    /**
     * 組成一筆最終提交。
     *
     * @param gameId 場地。
     * @param decisionKey 提示的決策鍵。
     * @param kind 提交種類。
     * @param token 動作或選項。
     * @param tileIds 選的牌。
     * @param panelMatchId 經選牌確認面板送出時面板的場次。
     * @return 提交。
     */
    private fun selection(
        gameId: Uuid,
        decisionKey: String,
        kind: PlayerDecisionSelectionKindDto,
        token: String?,
        tileIds: List<Uuid>,
        panelMatchId: Uuid? = null,
    ) = PlayerDecisionSelectionDto(
        gameId = gameId.toString(),
        decisionKey = decisionKey,
        kind = kind,
        token = token,
        tileIds = tileIds.map(Uuid::toString),
        submissionId = "submission-1",
        panelMatchId = panelMatchId?.toString(),
    )

    /**
     * 記下讀對局次數，並可在指定的那一次讀取之後改變對局的倉庫。讀到的仍是改變之前的對局。
     *
     * @property delegate 實際的倉庫。
     */
    private class CountingGameRepository(private val delegate: GameRepository) : GameRepository by delegate {
        /** 已讀對局的次數。 */
        var reads = 0
            private set

        /** 改變之前要讀的次數。 */
        private var readsBeforeChange = 0

        /** 要做的改變。 */
        private var change: (suspend () -> Unit)? = null

        /**
         * 在第 [count] 次讀對局之後執行 [block]。
         *
         * @param count 讀對局的次數。
         * @param block 改變對局的內容。
         */
        fun afterRead(count: Int, block: suspend () -> Unit) {
            readsBeforeChange = count
            change = block
        }

        override suspend fun getGame(gameId: Uuid): Game? {
            val game = delegate.getGame(gameId)
            reads += 1
            if (reads == readsBeforeChange) checkNotNull(change).invoke()
            return game
        }
    }

    /**
     * 背景工作直接執行、主執行緒排隊的調度器。
     *
     * @property mainDispatcher 主執行緒。
     */
    private class UnconfinedWithMain(private val mainDispatcher: CoroutineDispatcher) : CoroutineDispatchers {
        override val main: CoroutineDispatcher get() = mainDispatcher
        override val io: CoroutineDispatcher get() = Dispatchers.Unconfined
        override val default: CoroutineDispatcher get() = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher get() = error("Not used in these tests")
        override val aiDecisionParallelism: Int get() = error("Not used in these tests")
    }

    /** 收到提交就關閉視窗、不改桌況的規則選擇，本身不開視窗。 */
    private object ClosingResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /** 記錄送給玩家的封包內容。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家、頻道與 JSON 內容。 */
        val sent = mutableListOf<Triple<ServerPlayer, ResourceLocation, String>>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 記下收件玩家、頻道與從封包內容讀出的文字。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            sent += Triple(player, channelId, buf.readUtf())
        }

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = error("Not used in these tests")
    }

    /** 測試用的牌與次數。 */
    private companion object {
        /** 不屬於任何選項或手牌的指令文字。 */
        const val WRONG_TOKEN = "wrong"

        /** 立直動作的 token。 */
        const val RIICHI_TOKEN = "mahjongcraft:riichi/declare_riichi"

        /** 接受的選項。 */
        const val ACCEPT_OPTION = "test:accept"

        /** 拒絕的選項。 */
        const val DECLINE_OPTION = "test:decline"

        /** ACTION 提交送進協調器之前讀對局的次數：驗證提示一次，建立命令前確認決策一次。 */
        const val ACTION_READS = 2

        /** 規則選擇提交送進協調器之前讀對局的次數：驗證提示一次。 */
        const val RULE_DECISION_READS = 1

        /** 聽任一張萬子的 1112345678999m。 */
        val TENPAI_TILES = listOf(1, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 9, 9).map { Tile.Numeric(Tile.Suit.Character, it) }

        /** 莊家剛摸到、打出後仍聽牌的 1p。 */
        val DRAWN_TILE = Tile.Numeric(Tile.Suit.Dot, 1)
    }
}
