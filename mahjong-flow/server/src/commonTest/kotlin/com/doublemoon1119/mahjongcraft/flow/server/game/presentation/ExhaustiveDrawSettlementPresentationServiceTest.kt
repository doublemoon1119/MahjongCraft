package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [ExhaustiveDrawSettlementPresentationService] 交出的流局結算準備。 */
class ExhaustiveDrawSettlementPresentationServiceTest {
    /** 保留準備、不立即執行的發布替身。 */
    private val publisher = FakeGamePresentationPublisher().apply { holdsExhaustiveDrawPreparations = true }

    /** 記下查詢規則模組次數的內建規則註冊中心。 */
    private val modules = CountingModuleRegistry(MahjongModuleRegistryImpl().also(::registerBundledRuleModules))

    /** 受測服務。 */
    private val service = ExhaustiveDrawSettlementPresentationService(publisher, modules)

    /** 交出準備時不查詢規則模組；查詢與排列等到執行準備時才進行。 */
    @Test
    fun `publishing does not prepare the request`() {
        val state = tableState()

        publish(state, revealedHands = emptyList())

        assertEquals(0, modules.lookups)
        publisher.heldExhaustiveDrawPreparations.single().prepare()
        assertEquals(1, modules.lookups)
    }

    /** 準備只讀取交出時複製的資料：之後改動呼叫端的聽牌集合，不影響這次結算顯示的聽牌。 */
    @Test
    fun `the preparation reads the waits copied at handoff`() {
        val state = tableState()
        val tenpai = state.players.first()
        val waits = mutableSetOf<Tile>(Tile.Numeric(Tile.Suit.Character, 1))
        val revealed = state.copy(publicTileEvidenceIds = tenpai.hand.allTiles.map { it.id }.toSet())

        publish(revealed, revealedHands = listOf(RevealedHandSettlement(tenpai.id, waits)), tenpaiPlayerIds = mutableSetOf(tenpai.id), previous = state)
        waits += Tile.Honor.East

        val request = publisher.heldExhaustiveDrawPreparations.single().prepare()
        val shown = request.players.first { it.ranking.playerId == tenpai.id }
        assertEquals(ExhaustiveDrawHandDisclosure.TENPAI, shown.handDisclosure)
        assertEquals(listOf(Tile.Numeric(Tile.Suit.Character, 1)), shown.waitingTiles)
    }

    /**
     * 以一般荒牌流局交出準備。
     *
     * @param current 結算後的桌況。
     * @param revealedHands 規則判定可公開的手牌。
     * @param tenpaiPlayerIds 聽牌玩家。
     * @param previous 結算前的桌況。
     */
    private fun publish(
        current: TableState,
        revealedHands: List<RevealedHandSettlement>,
        tenpaiPlayerIds: Set<Uuid> = emptySet(),
        previous: TableState = current,
    ) = service.publish(
        gameId = current.id,
        matchId = Uuid.random(),
        openingGeneration = 0L,
        previousState = previous,
        currentState = current,
        aiPlayerIds = emptySet(),
        reasonId = RiichiExhaustiveDrawReason.Normal.id,
        tenpaiPlayerIds = tenpaiPlayerIds,
        earlierWinSettlements = emptyList(),
        revealedHands = revealedHands,
    )

    /**
     * 建立四人日麻桌況。
     *
     * @return 每位玩家各有一張立牌的桌況。
     */
    private fun tableState() = FakeRiichiTableStateFactory.create(
        players = Wind.entries.mapIndexed { index, wind ->
            FakeMahjongPlayerFactory.create(
                initialSeat = wind,
                hand = FakeHandFactory.create(listOf(Tile.Numeric(Tile.Suit.Character, index + 1))),
            )
        },
        config = RiichiRuleConfig(),
    )

    /**
     * 記下查詢規則模組次數的規則註冊中心，其餘委派給 [delegate]。
     *
     * @property delegate 實際的規則註冊中心。
     */
    private class CountingModuleRegistry(private val delegate: MahjongModuleRegistry) : MahjongModuleRegistry by delegate {
        /** 查詢規則模組的次數。 */
        var lookups = 0
            private set

        override fun <T : MahjongRuleConfig> getModule(config: T): MahjongRuleModule<T> {
            lookups++
            return delegate.getModule(config)
        }
    }
}
