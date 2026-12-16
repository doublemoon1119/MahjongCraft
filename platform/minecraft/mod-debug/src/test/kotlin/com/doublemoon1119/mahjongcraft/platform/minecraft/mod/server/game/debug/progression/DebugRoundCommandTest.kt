package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ForcedRoundEndResult
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameter
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameterValues
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndResolution
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionCandidate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionParse
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 `round end` 依牌桌規則轉換、解析選項，並把強制結束的結果轉成回覆。 */
class DebugRoundCommandTest {
    /**
     * 一次強制結束收到的引數。
     *
     * @property round 讀到的對局。
     * @property loadGeneration 讀取時的載入代數。
     * @property values 寫出的參數。
     */
    private data class Call(val round: Game, val loadGeneration: Long, val values: Map<String, ForcedRoundEndValue>)

    /**
     * 有一張日麻牌桌的測試環境。
     *
     * @param registerModules 註冊這個測試使用的規則模組。
     */
    private class Fixtures(registerModules: MahjongModuleRegistryImpl.() -> Unit = { registerBundledRuleModules(this) }) {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val moduleRegistry = MahjongModuleRegistryImpl().apply(registerModules)
        val table: TableState = FakeRiichiTableStateFactory.create(
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it) },
            config = RiichiRuleConfig(),
        )
        val calls = mutableListOf<Call>()

        /**
         * 以 [result] 作為強制結束的結果執行指令。
         *
         * @param optionsText 選項文字；沒寫選項時為 null。
         * @param result 強制結束的結果。
         * @param tableId 牌桌識別碼。
         * @param gameRepository 讀取對局的儲存庫。
         * @return 回覆。
         */
        suspend fun run(
            optionsText: String?,
            result: ForcedRoundEndResult = ForcedRoundEndResult.Ended,
            tableId: Uuid = table.id,
            gameRepository: GameRepository = repository,
        ): RoundEndReply = endRoundAt(
            tableId = tableId,
            optionsText = optionsText,
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
        ) { round, loadGeneration, values ->
            calls += Call(round, loadGeneration, values)
            result
        }
    }

    /** 日麻宣告的參數依列出順序成為選項，補全列出可選名稱與範圍，解析出對應的參數值。 */
    @Test
    fun `riichi parameters become options`() {
        val declaration = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()).forcedRoundEndDeclaration()
        val options = ForcedRoundEndOptions.of(declaration)

        assertEquals(
            expected = listOf(DebugOptionCandidate(text = "dealer=", tooltip = "pass | repeat"), DebugOptionCandidate(text = "combo=", tooltip = "0..99")),
            actual = options.syntax.suggest("[").candidates,
        )
        assertEquals(listOf("pass", "repeat"), options.syntax.suggest("[dealer=").candidates.map { it.text })
        val parsed = assertIs<DebugOptionParse.Parsed>(options.syntax.parse("[combo=5,dealer=repeat]")).options
        assertEquals(
            expected = mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"), "combo" to ForcedRoundEndValue.WholeNumber(5)),
            actual = options.values(parsed),
        )
        assertEquals(emptyMap(), options.values(assertIs<DebugOptionParse.Parsed>(options.syntax.parse("[]")).options))
    }

    /** 寫出的選項與讀到的對局、讀取時的載入代數交給強制結束；結束時回覆並標示已結束。沒寫選項時不帶參數。 */
    @Test
    fun `the read game, its load generation and the written values reach the forced end`() = runTest {
        val fixtures = Fixtures()
        fixtures.repository.setTableState(fixtures.table)
        val read = assertNotNull(fixtures.repository.getGame(fixtures.table.id))

        val ended = fixtures.run("[dealer=repeat, combo=7]")
        val plain = fixtures.run(null)

        assertTrue(ended.ended)
        assertNull(ended.ruleFailure)
        assertEquals(
            expected = listOf(
                Call(read, fixtures.repository.loadGeneration(), mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"), "combo" to ForcedRoundEndValue.WholeNumber(7))),
                Call(read, fixtures.repository.loadGeneration(), emptyMap()),
            ),
            actual = fixtures.calls,
        )
        assertTrue(plain.ended)
    }

    /** 選項有誤時不強制結束，回覆指出錯誤與它在選項文字中的位置。沒有對局時回覆找不到對局。 */
    @Test
    fun `invalid options and a missing game end nothing`() = runTest {
        val fixtures = Fixtures()
        fixtures.repository.setTableState(fixtures.table)

        val invalid = fixtures.run("[combo=100]")
        val missing = fixtures.run(null, tableId = Uuid.random())

        assertEquals(emptyList(), fixtures.calls)
        assertTrue(invalid.message.contains("combo") && invalid.message.contains("position 8"), invalid.message)
        assertEquals(RoundEndReply("Game not found"), missing)
    }

    /** 讀取對局期間存檔重新載入時不強制結束，請發起者再下一次指令。 */
    @Test
    fun `a reload while reading the game ends nothing`() = runTest {
        val fixtures = Fixtures()
        fixtures.repository.setTableState(fixtures.table)
        var generation = fixtures.repository.loadGeneration()
        val reloading = object : GameRepository by fixtures.repository {
            override fun loadGeneration(): Long = generation

            override suspend fun getGame(gameId: Uuid): Game? = fixtures.repository.getGame(gameId).also { generation++ }
        }

        val reply = fixtures.run(null, gameRepository = reloading)

        assertEquals(emptyList(), fixtures.calls)
        assertEquals(RoundEndReply("The game was reloaded while reading it; run the command again"), reply)
    }

    /** 拒絕時只回覆原因；規則失敗時另帶要記錄的場次、規則與失敗。 */
    @Test
    fun `rejections are replied and rule failures are reported`() = runTest {
        val fixtures = Fixtures()
        fixtures.repository.setTableState(fixtures.table)
        val matchId = assertNotNull(fixtures.repository.getGame(fixtures.table.id)).matchId
        val failure = IllegalStateException("resolve failed")

        val rejected = fixtures.run(null, ForcedRoundEndResult.Rejected("not now"))
        val failed = fixtures.run(null, ForcedRoundEndResult.RuleFailed("rule broke", failure))

        assertEquals(RoundEndReply("not now"), rejected)
        assertEquals("rule broke", failed.message)
        assertEquals(false, failed.ended)
        val reported = assertNotNull(failed.ruleFailure)
        assertEquals(matchId, reported.matchId)
        assertEquals(RiichiRuleModuleIds.RIICHI, reported.ruleModuleId)
        assertSame(failure, reported.failure)
    }

    /** 查不到這一局的規則時不強制結束，回覆原因並帶上要記錄的失敗，規則識別碼留空。 */
    @Test
    fun `a missing rule ends nothing and is reported`() = runTest {
        val fixtures = Fixtures(registerModules = {})
        fixtures.repository.setTableState(fixtures.table)

        val reply = fixtures.run(null)

        assertEquals(emptyList(), fixtures.calls)
        assertEquals(false, reply.ended)
        val reported = assertNotNull(reply.ruleFailure)
        assertNull(reported.ruleModuleId)
        assertNotNull(reported.failure)
    }

    /** 規則宣告的參數有誤或宣告時丟出例外時不強制結束，回覆原因並帶上要記錄的失敗。 */
    @Test
    fun `a broken declaration ends nothing and is reported`() = runTest {
        listOf<() -> ForcedRoundEndDeclaration>(
            { error("declaration failed") },
            { duplicatedKeys() },
        ).forEach { declare ->
            val fixtures = Fixtures(
                registerModules = {
                    register(
                        definition = MahjongModuleDefinition(RiichiRuleConfig::class, "test:broken_forced_end") { config, id ->
                            BrokenDeclarationModule(RiichiRuleModule(id, config), declare)
                        },
                    )
                },
            )
            fixtures.repository.setTableState(fixtures.table)

            val reply = fixtures.run(null)

            assertEquals(emptyList(), fixtures.calls)
            assertEquals(false, reply.ended)
            assertEquals("test:broken_forced_end", assertNotNull(reply.ruleFailure).ruleModuleId)
        }
    }

    /**
     * 以委派保留日麻規則、只換掉強制結束參數宣告的規則。
     *
     * @param delegate 提供其餘規則的日麻規則。
     * @property declare 建立宣告的方式。
     */
    private class BrokenDeclarationModule(
        delegate: RiichiRuleModule,
        private val declare: () -> ForcedRoundEndDeclaration,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        override fun forcedRoundEndDeclaration(): ForcedRoundEndDeclaration = declare()
    }

    private companion object {
        /**
         * 建立參數名稱重複的宣告。
         *
         * @return 宣告。
         */
        fun duplicatedKeys(): ForcedRoundEndDeclaration = object : ForcedRoundEndDeclaration {
            override val parameters: List<ForcedRoundEndParameter> = List(2) { ForcedRoundEndParameter("dealer", ForcedRoundEndParameterValues.Choices(listOf("pass"))) }

            override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution = ForcedRoundEndResolution.Rejected("unused")
        }
    }
}
