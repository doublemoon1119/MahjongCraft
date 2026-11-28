package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DiscardReactionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionSource
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGameEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證捨牌反應選項會經過玩家與 AI 共用的合法動作查詢與反應解析鏈。 */
class DiscardReactionOptionsTest {
    /** 擴充反應、暗槓與加槓不應穿過共用查詢成為可送出的捨牌反應。 */
    @Test
    fun `legal action query keeps only supported discard reactions`() {
        val fixture = createFixture()

        val result = fixture.useCase.resolve(fixture.table, fixture.respondent.id)

        assertEquals(
            expected = listOf(
                GameAction.Pon(fixture.discarded.id, listOf(fixture.handTileA.id, fixture.handTileB.id)),
                GameAction.Pass,
            ),
            actual = assertIs<Outcome.Success<List<GameAction>>>(result).value,
        )
    }

    /** 反應解析器只用過濾後的實際資格建立等待視窗，合法碰仍會保留。 */
    @Test
    fun `discard reaction resolver creates pending reaction for supported pon only`() {
        val fixture = createFixture()

        val result = DiscardReactionResolver.resolve(
            stateBeforeDiscard = fixture.table.copy(turnPhase = TurnPhase.AwaitingDraw),
            stateAfterDiscard = fixture.table.copy(turnPhase = TurnPhase.AwaitingDraw),
            module = fixture.module,
            discarderId = fixture.discarder.id,
            discardedTile = fixture.discarded,
        )

        assertNull(result.abortiveDrawReason)
        val pendingReaction = assertIs<PendingReaction>(result.tableState.pendingReaction)
        assertEquals(
            expected = PendingReaction(
                discarderId = fixture.discarder.id,
                tileId = fixture.discarded.id,
                eligiblePlayerIds = setOf(fixture.respondent.id),
                ronPlayerIds = emptySet(),
                id = pendingReaction.id,
            ),
            actual = pendingReaction,
        )
    }

    /** ABORTIVE_DRAW 必須由規則模組提供具體流局原因，不能靜默退回一般反應視窗。 */
    @Test
    fun `discard reaction resolver rejects abortive multi ron without a reason`() {
        val fixture = createFixture(includePon = false, includeRon = true, abortiveDrawReason = null)
        val secondRespondent = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.WEST,
            hand = Hand(
                tiles = listOf(
                    FakeIdentifiedTileFactory.create(Tile.Honor.South),
                    FakeIdentifiedTileFactory.create(Tile.Honor.South),
                ),
            ),
        )
        val state = fixture.table.copy(
            players = fixture.table.players + secondRespondent,
            config = RiichiRuleConfig(
                multiRonPolicy = MultiRonPolicy(
                    doubleRonResolution = RonResolution.ABORTIVE_DRAW,
                    tripleRonResolution = RonResolution.ABORTIVE_DRAW,
                ),
            ),
            turnPhase = TurnPhase.AwaitingDraw,
        )

        assertFailsWith<RuleContractViolationException> {
            DiscardReactionResolver.resolve(
                stateBeforeDiscard = state,
                stateAfterDiscard = state,
                module = fixture.module,
                discarderId = fixture.discarder.id,
                discardedTile = fixture.discarded,
            )
        }
        assertEquals(null, state.pendingReaction)
    }

    /** 沒有任何受支援的鳴牌資格時，不應因規則回傳的擴充或錯誤槓選項開啟等待視窗。 */
    @Test
    fun `discard reaction resolver does not create pending reaction without supported pon`() {
        val fixture = createFixture(includePon = false)

        val result = DiscardReactionResolver.resolve(
            stateBeforeDiscard = fixture.table.copy(turnPhase = TurnPhase.AwaitingDraw),
            stateAfterDiscard = fixture.table.copy(turnPhase = TurnPhase.AwaitingDraw),
            module = fixture.module,
            discarderId = fixture.discarder.id,
            discardedTile = fixture.discarded,
        )

        assertNull(result.abortiveDrawReason)
        assertNull(result.tableState.pendingReaction)
    }

    /** 真正的回應用例也必須拒絕規則回傳但共用流程不支援的擴充反應，且不留下任何副作用。 */
    @Test
    fun `respond to discard rejects unsupported extension without changing state`() = runTest {
        val fixture = createFixture()
        val repository = FakeGameRepository().apply { setTableState(fixture.table) }
        val moduleRegistry = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(RiichiRuleConfig::class, TEST_RULE_ID) { config, _ ->
                    TestRuleModule(RiichiRuleModule(TEST_RULE_ID, config))
                },
            )
            freeze()
        }
        val snapshotSynchronizer = GameSnapshotSynchronizer(
            gameRepository = repository,
            snapshotRepository = FakeGameSnapshotRepository(),
            visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        )
        val winDetails = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry).apply { freeze() }
        val useCase = RespondToDiscardUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            handSortPreferenceStore = HandSortPreferenceStore(),
            eventPublisher = FakeGameEventPublisher(),
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationHandoff = WinPresentationHandoff(),
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winDetails,
            postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply { freeze() },

            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        )

        val result = useCase(
            gameId = fixture.table.id,
            playerId = fixture.respondent.id,
            action = GameAction.Extension(TestReactionAction),
            reactionId = checkNotNull(fixture.table.pendingReaction).id,
        )

        assertTrue(result is Outcome.Error)
        assertEquals(fixture.table, repository.getTableState(fixture.table.id))
        assertTrue(repository.historyDrafts.isEmpty())
    }

    /**
     * 建立包含捨牌反應視窗的測試桌況。
     *
     * @param includePon 是否讓測試規則提供合法碰資格。
     * @param includeRon 是否讓測試規則提供合法榮和資格。
     * @param abortiveDrawReason 多人榮和時規則宣告的途中流局原因。null 表示不流局。
     */
    private fun createFixture(
        includePon: Boolean = true,
        includeRon: Boolean = false,
        abortiveDrawReason: ExhaustiveDrawReason? = null,
    ): Fixture {
        val discarded = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val handTileA = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val handTileB = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val discarder = FakeMahjongPlayerFactory.create(
            discardPile = FakeDiscardPile().discardTile(discarded),
        )
        val respondent = FakeMahjongPlayerFactory.create(
            hand = Hand(tiles = listOf(handTileA, handTileB)),
        )
        val table = FakeTableStateFactory.create(
            players = listOf(discarder, respondent),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarder.id, discarded.id, setOf(respondent.id), ronPlayerIds = setOf(respondent.id), id = Uuid.random()),
        )
        val module = TestRuleModule(RiichiRuleModule(TEST_RULE_ID, RiichiRuleConfig()), includePon, includeRon, abortiveDrawReason)
        return Fixture(
            table = table,
            discarder = discarder,
            respondent = respondent,
            discarded = discarded,
            handTileA = handTileA,
            handTileB = handTileB,
            module = module,
            useCase = GetLegalActionsUseCase(
                gameRepository = FakeGameRepository(),
                moduleRegistry = MahjongModuleRegistryImpl().apply {
                    register(
                        definition = MahjongModuleDefinition(RiichiRuleConfig::class, TEST_RULE_ID) { config, _ ->
                            TestRuleModule(RiichiRuleModule(TEST_RULE_ID, config), includePon, includeRon, abortiveDrawReason)
                        },
                    )
                    freeze()
                },
            ),
        )
    }

    /**
     * 捨牌反應測試所需的權威桌況、規則模組與查詢用例。
     *
     * @property table 捨牌反應前的桌況。
     * @property discarder 打出牌的玩家。
     * @property respondent 等待反應的玩家。
     * @property discarded 其他玩家剛打出的牌。
     * @property handTileA 反應玩家用於碰牌的第一張手牌。
     * @property handTileB 反應玩家用於碰牌的第二張手牌。
     * @property module 直接交給反應解析器的測試規則模組。
     * @property useCase 透過 registry 查詢合法動作的用例。
     */
    private data class Fixture(
        val table: TableState,
        val discarder: MahjongPlayer,
        val respondent: MahjongPlayer,
        val discarded: IdentifiedTile,
        val handTileA: IdentifiedTile,
        val handTileB: IdentifiedTile,
        val module: TestRuleModule,
        val useCase: GetLegalActionsUseCase,
    )

    /**
     * 只替換反應資格查詢的測試規則模組，其餘行為委派給正式日麻規則。
     *
     * @property delegate 實際提供其他規則行為的日麻規則模組。
     * @property includePon 是否在捨牌反應資格中提供合法碰。
     * @property includeRon 是否在捨牌反應資格中提供合法榮和。
     * @property abortiveDrawReason 多人榮和時宣告的途中流局原因。null 表示不流局。
     */
    private class TestRuleModule(
        private val delegate: MahjongRuleModule<RiichiRuleConfig>,
        private val includePon: Boolean = true,
        private val includeRon: Boolean = false,
        private val abortiveDrawReason: ExhaustiveDrawReason? = null,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        override fun resolveMultiRonAbortiveDraw(): ExhaustiveDrawReason? = abortiveDrawReason

        override fun createLegalActionValidator(): LegalActionValidator = object : LegalActionValidator {
            override fun getLegalActions(context: LegalActionContext): List<GameAction> {
                if (context.source is LegalActionSource.Discard) {
                    val incomingTile = context.incomingTile ?: return emptyList()
                    return buildList {
                        add(GameAction.Extension(TestReactionAction))
                        if (includePon) {
                            add(GameAction.Pon(incomingTile.id, context.player.hand.tiles.take(2).map { it.id }))
                        }
                        if (includeRon) add(GameAction.Ron(incomingTile.id))
                        add(GameAction.Pass)
                        add(GameAction.Kan(GameAction.KanType.CLOSED_KAN, incomingTile.id, emptyList()))
                        add(GameAction.Kan(GameAction.KanType.ADDED_KAN, incomingTile.id, emptyList()))
                    }
                }
                return delegate.createLegalActionValidator().getLegalActions(context)
            }
        }
    }

    /** 代表規則可能回傳、但目前流程不支援的擴充反應。 */
    private data object TestReactionAction : ExtensionGameAction {
        override val id: String = "test:reaction"
    }

    private companion object {
        /** 測試規則模組的識別碼。 */
        const val TEST_RULE_ID = "test:reaction-rule"
    }
}
