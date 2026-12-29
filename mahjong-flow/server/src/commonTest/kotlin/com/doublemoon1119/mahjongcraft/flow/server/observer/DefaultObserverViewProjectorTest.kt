package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.automaticControlSnapshotFor
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.conservativeSnapshotFor
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.mapTiles
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.resolveTileAreas
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證預設投影依身分裁切，並在規則程式碼失敗時只降級失敗的部分。 */
class DefaultObserverViewProjectorTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 東家。 */
    private val hostId = Uuid.random()

    /** 南家。 */
    private val secondId = Uuid.random()

    /** 內建規則的觀看政策。 */
    private val real: GameVisibilityPolicy = MahjongModuleRegistryImpl().also(::registerBundledRuleModules).let { registry ->
        GameVisibilityPolicyImpl(registry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
    }

    /** 桌況裁切時拋出的失敗。`null` 時正常裁切。 */
    private var tableFailure: Throwable? = null

    /** 規則選擇時拋出的失敗。`null` 時正常產生。 */
    private var ruleDecisionFailure: Throwable? = null

    /** 建立手牌分析器時拋出的失敗。`null` 時正常分析。 */
    private var analysisFailure: Throwable? = null

    /** 內建規則，建立手牌分析器時可插入失敗。 */
    private val analysisModules: MahjongModuleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules).let { registry ->
        object : MahjongModuleRegistry by registry {
            override fun <T : MahjongRuleConfig> getModule(config: T): MahjongRuleModule<T> {
                val module = registry.getModule(config)
                return object : MahjongRuleModule<T> by module {
                    override fun createDiscardReadinessAnalyzer() = analysisFailure?.let { throw it } ?: module.createDiscardReadinessAnalyzer()
                }
            }
        }
    }

    /** 各種裁切的呼叫紀錄。 */
    private val calls = mutableListOf<String>()

    /** 降級通知。 */
    private val degraded = mutableListOf<Throwable>()

    /** 可插入失敗並記錄呼叫的觀看政策。 */
    private val visibility = object : GameVisibilityPolicy by real {
        override fun snapshotFor(game: Game, observerId: Uuid): TableStateSnapshot {
            calls += "observer"
            tableFailure?.let { throw it }
            return real.snapshotFor(game, observerId)
        }

        override fun publicSnapshotFor(game: Game): TableStateSnapshot {
            calls += "public"
            tableFailure?.let { throw it }
            return real.publicSnapshotFor(game)
        }

        override fun ruleDecisionSnapshotFor(game: Game, observerId: Uuid): RuleDecisionSnapshot? {
            calls += "ruleDecision"
            ruleDecisionFailure?.let { throw it }
            return real.ruleDecisionSnapshotFor(game, observerId)
        }
    }

    /** 受測的投影。 */
    private val projector = DefaultObserverViewProjector(
        visibilityPolicy = visibility,
        handReadinessVisibilityPolicy = HandReadinessVisibilityPolicy(
            moduleRegistry = analysisModules,
            visibilityPolicy = visibility,
        ),
        spectatorHandAnalysisPolicy = SpectatorHandAnalysisPolicy(
            moduleRegistry = analysisModules,
            visibilityPolicy = real,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        moduleRegistry = analysisModules,
        failurePolicy = ExtensionFailurePolicy.Default,
        failureListener = { _, _, failure -> degraded += failure },
    )

    /** 測試對局的版本。 */
    private val revision = 7L

    /** 測試對局。 */
    private val game = testGame(venueId, hostId, secondId).copy(openingGeneration = 2L)

    @Test
    fun `no role hides the venue and an empty venue is vacant`() {
        assertEquals(ObserverView.HIDDEN, projector.project(game, revision, Uuid.random(), ObserverRole.NONE))
        assertEquals(ObserverBase.Vacant, projector.project(null, null, Uuid.random(), ObserverRole.PUBLIC).base)
    }

    @Test
    fun `a room is shown from the observer's point of view`() {
        val room = testRoom(venueId, hostId)

        assertEquals(ObserverBase.Room(room.toSnapshot(hostId)), projector.project(room, null, hostId, ObserverRole.ROOM_MEMBER).base)
    }

    @Test
    fun `a seated player gets the participant cut once and the private extras`() {
        val base = assertIs<ObserverBase.Game>(projector.project(game, revision, hostId, ObserverRole.SEATED).base)

        assertEquals(real.snapshotFor(game, hostId), base.game)
        assertEquals(game.matchId, base.matchId)
        assertEquals(game.openingGeneration, base.openingGeneration)
        assertEquals(revision, base.revision)
        assertEquals(listOf("observer", "ruleDecision"), calls, "The hand analysis reuses the same cut")
    }

    @Test
    fun `a seated player gets their own automatic control settings of this match`() {
        val view = projector.project(game, revision, hostId, ObserverRole.SEATED)

        val automaticControl = assertNotNull(view.automaticControl)
        assertEquals(game.automaticControlSnapshotFor(hostId, analysisModules), automaticControl)
        assertEquals(game.matchId, automaticControl.matchId)
    }

    @Test
    fun `only a seated player of a running match gets automatic control settings`() {
        assertNull(projector.project(game, revision, Uuid.random(), ObserverRole.SPECTATOR).automaticControl)
        assertNull(projector.project(game, revision, Uuid.random(), ObserverRole.PUBLIC).automaticControl)
        assertNull(projector.project(testRoom(venueId, hostId), null, hostId, ObserverRole.ROOM_MEMBER).automaticControl)
        assertNull(projector.project(game.copy(isMatchOver = true), revision, hostId, ObserverRole.SEATED).automaticControl)
    }

    @Test
    fun `a spectator gets the spectator cut without private extras`() {
        val outsiderId = Uuid.random()

        val base = assertIs<ObserverBase.Game>(projector.project(game, revision, outsiderId, ObserverRole.SPECTATOR).base)

        assertEquals(real.snapshotFor(game, outsiderId), base.game)
        assertNull(base.ruleDecision)
        assertNull(base.handReadinessAnalysis)
        assertEquals(listOf("observer"), calls)
    }

    /** 快照中有牌面的牌張數。 */
    private fun TableStateSnapshot.faceCount(): Int {
        var count = 0
        mapTiles { tile -> tile.also { if (it.face != null) count++ } }
        return count
    }

    /** 所有牌張都記為公開證據的對局，讓保守降級一定帶出牌面。 */
    private fun gameWithPublicEvidence(): Game = game.copy(
        tableState = game.tableState.copy(publicTileEvidenceIds = game.tableState.resolveTileAreas().mapTo(mutableSetOf()) { it.tile.id }),
    )

    @Test
    fun `the public role gets the public cut even when spectators may see hands`() {
        val evidenced = gameWithPublicEvidence()

        val base = assertIs<ObserverBase.Game>(projector.project(evidenced, revision, Uuid.random(), ObserverRole.PUBLIC).base)

        assertEquals(real.publicSnapshotFor(evidenced), base.game)
        assertEquals(0, base.game.faceCount())
        assertNull(base.ruleDecision)
        assertNull(base.handReadinessAnalysis)
        assertEquals(listOf("public"), calls)
    }

    @Test
    fun `a failed public cut falls back to a table without faces`() {
        val evidenced = gameWithPublicEvidence()
        tableFailure = IllegalStateException("table")
        assertTrue(evidenced.conservativeSnapshotFor(Uuid.random()).faceCount() > 0, "The conservative table would reveal public evidence")

        val base = assertIs<ObserverBase.Game>(projector.project(evidenced, revision, Uuid.random(), ObserverRole.PUBLIC).base)

        assertEquals(0, base.game.faceCount())
        assertEquals(listOf(tableFailure), degraded)
    }

    @Test
    fun `a failed table cut falls back to the conservative table without extras`() {
        tableFailure = IllegalStateException("table")

        val base = assertIs<ObserverBase.Game>(projector.project(game, revision, hostId, ObserverRole.SEATED).base)

        assertEquals(game.conservativeSnapshotFor(hostId), base.game)
        assertNull(base.ruleDecision)
        assertNull(base.handReadinessAnalysis)
        assertEquals(listOf(tableFailure), degraded)
    }

    /** 房間對旁觀者公開手牌時只有旁觀者取得各家的分析，桌況裁切失敗時不附上。 */
    @Test
    fun `only a spectator with a complete table gets the analysis of every hand`() {
        val open = game.copy(flowConfig = game.flowConfig.copy(spectatingPolicy = SpectatingPolicy.ENABLED, spectatorHandVisibility = SpectatorHandVisibility.REVEALED))
        fun analysisOf(observerId: Uuid, role: ObserverRole) = assertIs<ObserverBase.Game>(projector.project(open, revision, observerId, role).base).spectatorHandAnalysis

        assertNotNull(analysisOf(Uuid.random(), ObserverRole.SPECTATOR))
        assertNull(analysisOf(hostId, ObserverRole.SEATED))
        assertNull(analysisOf(Uuid.random(), ObserverRole.PUBLIC))
        tableFailure = IllegalStateException("table")
        assertNull(analysisOf(Uuid.random(), ObserverRole.SPECTATOR))
    }

    @Test
    fun `a failed rule decision drops only the rule decision`() {
        ruleDecisionFailure = IllegalStateException("rule decision")

        val base = assertIs<ObserverBase.Game>(projector.project(game, revision, hostId, ObserverRole.SEATED).base)

        assertEquals(real.snapshotFor(game, hostId), base.game)
        assertNull(base.ruleDecision)
        assertEquals(listOf(ruleDecisionFailure), degraded)
    }

    @Test
    fun `a failed hand analysis drops only the hand analysis`() {
        val expected = assertIs<ObserverBase.Game>(projector.project(game, revision, hostId, ObserverRole.SEATED).base)
        analysisFailure = IllegalStateException("analysis")

        val base = assertIs<ObserverBase.Game>(projector.project(game, revision, hostId, ObserverRole.SEATED).base)

        assertEquals(expected.copy(handReadinessAnalysis = null), base)
        assertEquals(listOf(analysisFailure), degraded)
    }

    @Test
    fun `a failure that cannot be isolated is rethrown`() {
        tableFailure = AssertionError("fatal")

        assertFailsWith<AssertionError> { projector.project(game, revision, hostId, ObserverRole.SEATED) }
        assertEquals(emptyList(), degraded)
    }
}
