package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.TableBreakPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataLoadCause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.RecordingTableRemovalNotifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableCleanupQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableBlockLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableControllerRef
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.createTestAppCoroutineScope
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TableLifecycleService] 的玩家破壞事件、方塊替換與同 UUID 過期副本的測試。 */
class TableLifecycleServiceTest {
    /** 另一筆交易持有權威狀態的鎖時，破壞判斷仍依已發布狀態立即回答，不等待鎖。 */
    @Test
    fun `break decision does not wait for a transaction holding the lock`() = runTest {
        val fixture = Fixture(breakPolicy = TableBreakPolicy.DENY_WHILE_OCCUPIED)
        fixture.initialize()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch {
            fixture.store.update { state ->
                entered.complete(Unit)
                release.await()
                AuthoritativeStateUpdate(state = state, result = Unit)
            }
        }
        entered.await()

        assertFalse(fixture.lifecycleService.isBreakAllowed(fixture.tableId))
        assertTrue(fixture.lifecycleService.isBreakAllowed(Uuid.random()))

        release.complete(Unit)
        holder.join()
    }

    /** 方塊替換已完成清理時，玩家破壞清理針對的位置項目已不存在，不得再次執行清理或通知牌桌結束。 */
    @Test
    fun `player-broken cleanup is stale after block replacement removed location`() = runTest {
        val fixture = Fixture()
        fixture.initialize()

        val replacementResult = fixture.cleanupService.cleanupMissing(fixture.entry)
        val afterEventResult = fixture.lifecycleService.cleanupPlayerBroken(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_ROOM, replacementResult)
        assertEquals(OrphanedTableCleanupResult.STALE_REQUEST, afterEventResult)
        assertNull(fixture.locations.get(fixture.tableId))
        assertNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertTrue(fixture.endedTableIds.isEmpty())
    }

    /** 沒有先發生方塊替換時，玩家破壞事件排入的清理應移除目前的桌子，並通知牌桌已結束。 */
    @Test
    fun `player break event cleans current table location`() = runTest {
        val fixture = Fixture()
        fixture.initialize()

        fixture.lifecycleService.onPlayerBroken(fixture.tableId, fixture.entry.location)
        fixture.drainCleanupQueue()

        assertNull(fixture.locations.get(fixture.tableId))
        assertNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertNull(fixture.memberships.getVenueId(fixture.playerId))
        assertEquals(listOf(fixture.tableId), fixture.endedTableIds)
    }

    /** 拆掉進行中的牌桌時提交通知丟出嚴重錯誤：位置、對局與成員照常清除，牌桌結束通知照常送出，錯誤在之後才往外丟。 */
    @Test
    fun `player-broken cleanup of a game finishes before a fatal commit notification is rethrown`() = runTest {
        val fixture = Fixture()
        fixture.initializeGame()
        fixture.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw CleanupFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<CleanupFatalError> { fixture.lifecycleService.cleanupPlayerBroken(fixture.entry) }

        assertNull(fixture.locations.get(fixture.tableId))
        assertNull(fixture.store.snapshot().games[fixture.tableId])
        assertNull(fixture.memberships.getVenueId(fixture.playerId))
        assertEquals(listOf(fixture.tableId), fixture.endedTableIds)
    }

    /** 位置遺失清理移除進行中的對局時提交通知丟出嚴重錯誤：位置、對局與成員照常清除，錯誤在之後才往外丟。 */
    @Test
    fun `missing table cleanup of a game finishes before a fatal commit notification is rethrown`() = runTest {
        val fixture = Fixture()
        fixture.initializeGame()
        fixture.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw CleanupFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<CleanupFatalError> { fixture.cleanupService.cleanupMissing(fixture.entry) }

        assertNull(fixture.locations.get(fixture.tableId))
        assertNull(fixture.store.snapshot().games[fixture.tableId])
        assertNull(fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class CleanupFatalError : Error("cleanup fatal error")

    /** 清理仍在排隊時同一 UUID 的桌子已在另一位置重新登記，排隊中的清理不得移除新來源。 */
    @Test
    fun `queued player-broken cleanup keeps a source re-registered while queued`() = runTest {
        val fixture = Fixture()
        fixture.initialize()
        val gate = CompletableDeferred<Unit>()
        fixture.cleanupQueue.submit(tableId = fixture.tableId, description = "test gate") { gate.await() }

        fixture.lifecycleService.onPlayerBroken(fixture.tableId, fixture.entry.location)
        val newEntry = fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 32, 64, 0))
        gate.complete(Unit)
        fixture.drainCleanupQueue()

        assertSame(newEntry, fixture.locations.get(fixture.tableId))
        assertNotNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 清理仍在排隊時同一張桌子放回原位重新登記：換了新的位置項目，排隊中的清理過期，不移除放回的桌子。 */
    @Test
    fun `queued player-broken cleanup keeps a table returned to the same place`() = runTest {
        val fixture = Fixture()
        fixture.initialize()
        val gate = CompletableDeferred<Unit>()
        fixture.cleanupQueue.submit(tableId = fixture.tableId, description = "test gate") { gate.await() }

        fixture.lifecycleService.onPlayerBroken(fixture.tableId, fixture.entry.location)
        val returned = fixture.locations.put(fixture.tableId, fixture.entry.location)
        gate.complete(Unit)
        fixture.drainCleanupQueue()

        assertTrue(returned !== fixture.entry)
        assertSame(returned, fixture.locations.get(fixture.tableId))
        assertNotNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 過期副本的控制點被非玩家來源替換：只搜尋舊桌與目前那張桌子附近的實體，索引、權威狀態與通知都不動。 */
    @Test
    fun `replacing a stale copy only clears its world entities`() = runTest {
        listOf(Fixture::initialize, Fixture::initializeGame).forEach { initialize ->
            val fixture = Fixture()
            initialize(fixture)
            val copy = fixture.placeCopy(STALE_POS)

            fixture.lifecycleService.onBlockReplaced(fixture.level, copy)
            fixture.drainCleanupQueue()

            fixture.assertCurrentUntouched()
            assertEquals(listOf(STALE_POS, CURRENT_POS), fixture.clearer.searchedAt)
            assertTrue(fixture.clearer.clearedAt.isEmpty())
        }
    }

    /** 玩家破壞過期副本的控制點或其他組成方塊：一律允許，之後只清除舊桌的實體，不排入強制移除。 */
    @Test
    fun `player breaking a stale copy leaves the current table alone`() = runTest {
        listOf(Fixture::initialize, Fixture::initializeGame).forEach { initialize ->
            listOf(STALE_POS, STALE_POS.east()).forEach { brokenPos ->
                val fixture = Fixture(breakPolicy = TableBreakPolicy.DENY_WHILE_OCCUPIED)
                initialize(fixture)
                val copy = fixture.placeCopy(STALE_POS)

                assertTrue(fixture.breakBlock(brokenPos, removedController = copy))
                fixture.drainCleanupQueue()

                fixture.assertCurrentUntouched()
                assertTrue(fixture.clearer.clearedAt.isEmpty())
            }
        }
    }

    /** 破壞許可只對目前登記的那張桌子套用政策：有人的桌子拒絕破壞，同 UUID 的過期副本允許。 */
    @Test
    fun `break policy denies the registered table but allows its stale copy`() = runTest {
        val fixture = Fixture(breakPolicy = TableBreakPolicy.DENY_WHILE_OCCUPIED)
        fixture.initialize()
        val current = fixture.placeCopy(CURRENT_POS)
        fixture.placeCopy(STALE_POS)

        assertFalse(fixture.breakBlock(CURRENT_POS, removedController = current))
        assertTrue(fixture.lifecycleService.beforePlayerBreak(fixture.level, fixture.player, STALE_POS, TABLE_PART))
    }

    /** 索引沒有這張桌子時，替換登記它並排入政策清理；保留政策留下的桌子，同一次玩家破壞（控制點與其他組成方塊）仍強制移除。 */
    @Test
    fun `player break removes a table the index did not know before the break`() = runTest {
        listOf(CURRENT_POS, CURRENT_POS.east()).forEach { brokenPos ->
            val fixture = Fixture(orphanPolicy = OrphanedTablePolicy.KEEP_AND_WARN)
            fixture.initialize()
            fixture.locations.remove(fixture.tableId)
            val table = fixture.placeCopy(CURRENT_POS)

            assertTrue(fixture.breakBlock(brokenPos, removedController = table))
            fixture.drainCleanupQueue()

            assertEquals(listOf(CURRENT_POS), fixture.clearer.clearedAt)
            assertNull(fixture.locations.get(fixture.tableId))
            assertNull(fixture.store.snapshot().rooms[fixture.tableId])
            assertEquals(listOf(fixture.tableId), fixture.endedTableIds)
        }
    }

    /** 索引就是被移除的桌子：保留政策下非玩家替換保留房間，玩家破壞（控制點與其他組成方塊）移除。 */
    @Test
    fun `replacement follows the orphan policy while a player break always removes`() = runTest {
        val replaced = Fixture(orphanPolicy = OrphanedTablePolicy.KEEP_AND_WARN)
        replaced.initialize()
        replaced.lifecycleService.onBlockReplaced(replaced.level, replaced.placeCopy(CURRENT_POS))
        replaced.drainCleanupQueue()
        assertNotNull(replaced.store.snapshot().rooms[replaced.tableId])
        assertEquals(listOf(CURRENT_POS), replaced.clearer.clearedAt)

        listOf(CURRENT_POS, CURRENT_POS.east()).forEach { brokenPos ->
            val fixture = Fixture(orphanPolicy = OrphanedTablePolicy.KEEP_AND_WARN)
            fixture.initialize()
            val table = fixture.placeCopy(CURRENT_POS)

            assertTrue(fixture.breakBlock(brokenPos, removedController = table))
            fixture.drainCleanupQueue()

            assertNull(fixture.locations.get(fixture.tableId))
            assertNull(fixture.store.snapshot().rooms[fixture.tableId])
            assertEquals(listOf(fixture.tableId), fixture.endedTableIds)
        }
    }

    /** 政策清理先移除了桌子：玩家破壞的清理已過期，不再移除也不通知。 */
    @Test
    fun `player-broken cleanup is stale after the policy cleanup removed the table`() = runTest {
        val fixture = Fixture(orphanPolicy = OrphanedTablePolicy.REMOVE_ALL)
        fixture.initialize()
        val table = fixture.placeCopy(CURRENT_POS)

        assertTrue(fixture.breakBlock(CURRENT_POS, removedController = table))
        fixture.drainCleanupQueue()

        assertNull(fixture.locations.get(fixture.tableId))
        assertNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertTrue(fixture.endedTableIds.isEmpty())
    }

    /** 玩家破壞的回呼看到索引沒有這張桌子時不做事。 */
    @Test
    fun `player break does nothing when the index no longer has the table`() = runTest {
        val fixture = Fixture()
        fixture.initialize()
        fixture.locations.remove(fixture.tableId)

        fixture.lifecycleService.onPlayerBroken(fixture.tableId, fixture.entry.location)
        fixture.drainCleanupQueue()

        assertNotNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertTrue(fixture.endedTableIds.isEmpty())
    }

    /** 擴充桌少一格仍然有效：破壞其中一格而控制點還在時，不排入強制移除。 */
    @Test
    fun `breaking a removable part of a table that keeps its controller does not remove it`() = runTest {
        val fixture = Fixture(orphanPolicy = OrphanedTablePolicy.KEEP_AND_WARN)
        fixture.initialize()
        fixture.placeCopy(CURRENT_POS)

        assertTrue(fixture.breakBlock(CURRENT_POS.east(), removedController = null))
        fixture.drainCleanupQueue()

        assertSame(fixture.entry, fixture.locations.get(fixture.tableId))
        assertNotNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertTrue(fixture.endedTableIds.isEmpty())
    }

    /**
     * 允許之後沒有成功破壞的那一次不留給之後的破壞：同一位玩家在同一格再次破壞時只作用於當時的桌子，
     * 另一個維度相同座標的破壞也不取用。
     */
    @Test
    fun `a break that never completed is not reused by a later break`() = runTest {
        val fixture = Fixture()
        fixture.initialize()
        fixture.placeCopy(CURRENT_POS)

        assertTrue(fixture.lifecycleService.beforePlayerBreak(fixture.level, fixture.player, CURRENT_POS, TABLE_PART))
        fixture.removeController(CURRENT_POS)
        fixture.lifecycleService.beforePlayerBreak(fixture.level, fixture.player, CURRENT_POS, Blocks.DIRT.defaultBlockState())
        fixture.lifecycleService.afterPlayerBreak(fixture.level, fixture.playerId, CURRENT_POS)

        fixture.placeCopy(CURRENT_POS)
        assertTrue(fixture.lifecycleService.beforePlayerBreak(fixture.level, fixture.player, CURRENT_POS, TABLE_PART))
        fixture.removeController(CURRENT_POS)
        fixture.lifecycleService.afterPlayerBreak(fixture.otherDimensionLevel, fixture.playerId, CURRENT_POS)
        fixture.drainCleanupQueue()

        assertSame(fixture.entry, fixture.locations.get(fixture.tableId))
        assertTrue(fixture.endedTableIds.isEmpty())
    }

    /**
     * 經由登記的伺服器事件：之後事件的方塊實體為 null（非控制點組成方塊）時照樣作用；另一位玩家的之後事件、
     * 或 tick 結束之後才到的之後事件，都不取用這次的紀錄。
     */
    @Test
    fun `registered break callbacks are keyed by player and expire at tick end`() = runTest {
        val fixture = Fixture()
        fixture.initialize()
        val events = RecordingServerEvents()
        fixture.lifecycleService.registerEvents(events)
        val otherPlayer = WorldRuntimeTestSupport.player(Uuid.random())
        val part = CURRENT_POS.east()
        fixture.placeCopy(CURRENT_POS)

        fun before() = events.beforeBreak.all { it(fixture.level, fixture.player, part, TABLE_PART) }

        assertTrue(before())
        fixture.removeController(CURRENT_POS)
        events.afterBreak.forEach { it(fixture.level, otherPlayer, part, TABLE_PART, null) }
        fixture.drainCleanupQueue()
        assertTrue(fixture.endedTableIds.isEmpty(), "the record was taken by another player's event")

        events.fire("tickEnd", fixture.level.server)
        events.afterBreak.forEach { it(fixture.level, fixture.player, part, TABLE_PART, null) }
        fixture.drainCleanupQueue()
        assertTrue(fixture.endedTableIds.isEmpty(), "the record outlived the tick")

        fixture.placeCopy(CURRENT_POS)
        assertTrue(before())
        fixture.removeController(CURRENT_POS)
        events.afterBreak.forEach { it(fixture.level, fixture.player, part, TABLE_PART, null) }
        fixture.drainCleanupQueue()
        assertEquals(listOf(fixture.tableId), fixture.endedTableIds)
    }

    /** 麻將資料無法讀取時：替換不清理也不登記位置，破壞其他方塊照常允許。 */
    @Test
    fun `unavailable data skips replacement cleanup`() = runTest {
        val fixture = Fixture()
        fixture.initialize()
        fixture.placeCopy(CURRENT_POS)
        fixture.dataStatus.report(
            problem = MahjongDataProblem(
                source = MahjongDataSource.AUTHORITATIVE_STATE,
                file = "test",
                cause = MahjongDataLoadCause.MissingExtension("example:missing"),
            ),
        )

        assertTrue(fixture.lifecycleService.beforePlayerBreak(fixture.level, fixture.player, CURRENT_POS.above(), Blocks.DIRT.defaultBlockState()))
        fixture.lifecycleService.onBlockReplaced(fixture.level, fixture.placeCopy(STALE_POS))
        fixture.drainCleanupQueue()

        fixture.assertCurrentUntouched()
        assertTrue(fixture.clearer.searchedAt.isEmpty())
        assertTrue(fixture.clearer.clearedAt.isEmpty())
    }

    /** 建立玩家破壞測試使用的權威與衍生狀態。 */
    private class Fixture(
        orphanPolicy: OrphanedTablePolicy = OrphanedTablePolicy.REMOVE_ALL,
        breakPolicy: TableBreakPolicy = TableBreakPolicy.ALLOW_AND_TERMINATE,
    ) {
        /** 測試桌子 UUID。 */
        val tableId = Uuid.random()

        /** 測試玩家 UUID。 */
        val playerId = Uuid.random()

        /** 權威狀態儲存。 */
        val store = AuthoritativeStateStore()

        /** 玩家 membership。 */
        val memberships = PlayerMembershipRepositoryImpl()

        /** 桌子位置索引。 */
        val locations = TableLocationRegistry()

        /** 初始位置索引項目，位置是 [CURRENT_POS]。 */
        val entry = locations.put(
            tableId = tableId,
            location = TableLocation("minecraft:overworld", CURRENT_POS.x, CURRENT_POS.y, CURRENT_POS.z),
        )

        /** 位置索引在初始項目之後的 dirty 寫入次數。 */
        var dirtyWrites = 0

        /** 桌子所在的主世界。 */
        val level: ServerLevel = levelIn(Level.OVERWORLD)

        /** 與 [level] 座標相同的另一個維度。 */
        val otherDimensionLevel: ServerLevel = levelIn(Level.NETHER)

        /** 破壞方塊的玩家。 */
        val player = WorldRuntimeTestSupport.player(playerId)

        /** 測試設定 state。 */
        private val configState = MinecraftServerConfigState(
            initialConfig = MinecraftServerConfig(orphanedTablePolicy = orphanPolicy, tableBreakPolicy = breakPolicy),
        )

        /** 記錄桌子移除通知生命週期。 */
        val removalNotifier = RecordingTableRemovalNotifier(locations)

        /** 實際 orphan cleanup 服務。 */
        val cleanupService = OrphanedTableCleanupService(
            authority = testServerSessionAuthority(store, memberships),
            locations = locations,
            configState = configState,
            removalNotifier = removalNotifier,
            restoreDebts = TablePropRestoreDebts(),
            presentation = FakeGamePresentationPublisher(),
        )

        /** 記錄世界實體的搜尋與清除。 */
        val clearer = RecordingWorldEntityClearer()

        /** 世界中的桌子方塊。 */
        val tableBlocks = FakeTableBlocks()

        /** 依序執行權威清理的佇列。 */
        val cleanupQueue = TableCleanupQueue(scope = createTestAppCoroutineScope(), dispatchers = TestCoroutineDispatchers())

        /** 麻將資料的讀取狀態。 */
        val dataStatus = MahjongDataStatus()

        /** 收到牌桌結束通知的牌桌，依通知順序排列。 */
        val endedTableIds = mutableListOf<Uuid>()

        /** 受測生命週期服務。 */
        val lifecycleService = TableLifecycleService(
            store = store,
            locations = locations,
            tableEndListeners = TableEndListeners().apply { register { tableId -> endedTableIds += tableId } },
            cleanupService = cleanupService,
            cleanupQueue = cleanupQueue,
            configState = configState,
            worldEntities = TableWorldEntities(listOf(clearer)),
            dataStatus = dataStatus,
            tableBlocks = tableBlocks,
            tableSources = TableSourceEvents.NONE,
        )

        init {
            locations.setDirtyListener { dirtyWrites++ }
        }

        /** 等待這張桌子目前已排入的清理全部完成。 */
        suspend fun drainCleanupQueue() {
            cleanupQueue.submit(tableId = tableId, description = "test drain") {}.join()
        }

        /**
         * 在 [controllerPos] 放一張同 UUID 的桌子：控制點與東邊一格組成方塊。
         *
         * @param controllerPos 控制方塊位置。
         * @return 這張桌子的控制點。
         */
        fun placeCopy(controllerPos: BlockPos): TableControllerRef {
            val table = TableControllerRef(tableId, controllerPos)
            tableBlocks.controllers[controllerPos] = tableId
            tableBlocks.parts[controllerPos] = table
            tableBlocks.parts[controllerPos.east()] = table
            return table
        }

        /** 移除 [controllerPos] 的控制方塊。 */
        fun removeController(controllerPos: BlockPos) {
            tableBlocks.controllers.remove(controllerPos)
        }

        /**
         * 依世界中的順序執行一次玩家破壞：破壞前回呼、移除方塊（含控制點被移除時的替換處理）、成功破壞後回呼。
         *
         * @param pos 被破壞的方塊。
         * @param removedController 這次破壞連帶移除的控制點；控制點留著時為 null。
         * @return 破壞前回呼是否允許。不允許時不移除方塊。
         */
        fun breakBlock(pos: BlockPos, removedController: TableControllerRef?): Boolean {
            if (!lifecycleService.beforePlayerBreak(level, player, pos, TABLE_PART)) return false
            tableBlocks.parts.remove(pos)
            if (removedController != null) {
                removeController(removedController.pos)
                lifecycleService.onBlockReplaced(level, removedController)
            }
            lifecycleService.afterPlayerBreak(level, playerId, pos)
            return true
        }

        /** 確認登記的那張桌子的索引項目、權威狀態與通知都沒有變動。 */
        suspend fun assertCurrentUntouched() {
            assertSame(entry, locations.get(tableId))
            assertEquals(0, dirtyWrites)
            val state = store.snapshot()
            assertTrue(state.rooms.containsKey(tableId) || state.games.containsKey(tableId))
            assertEquals(tableId, memberships.getVenueId(playerId))
            assertTrue(removalNotifier.begunTableIds.isEmpty())
            assertTrue(endedTableIds.isEmpty())
        }

        /** 建立包含測試 Room 與 membership 的初始狀態。 */
        suspend fun initialize() {
            val room = Room(
                id = tableId,
                hostId = playerId,
                gameConfig = GameConfig(FakeMahjongRuleConfig()),
                playerIds = listOf(playerId),
            )
            store.load(AuthoritativeStateSnapshot(rooms = mapOf(tableId to room)))
            memberships.claim(playerId, tableId)
        }

        /** 建立包含進行中對局與 membership 的初始狀態。 */
        suspend fun initializeGame() {
            val game = Game(
                tableState = FakeTableStateFactory.create(
                    id = tableId,
                    players = listOf(FakeMahjongPlayerFactory.create(id = playerId), FakeMahjongPlayerFactory.create()),
                ),
                flowConfig = GameFlowConfig(),
            )
            store.load(AuthoritativeStateSnapshot(games = mapOf(tableId to game)))
            memberships.claim(playerId, tableId)
        }

        private companion object {
            /** 同一個伺服器的世界。 */
            val server = WorldRuntimeTestSupport.server()

            /** 建立維度為 [dimension] 的世界。 */
            fun levelIn(dimension: ResourceKey<Level>): ServerLevel = WorldRuntimeTestSupport.level(server).also {
                WorldRuntimeTestSupport.put(it, Level::class.java, "dimension", dimension)
            }
        }
    }

    /** 以位置表示世界中的桌子方塊。 */
    private class FakeTableBlocks : TableBlockLookup {
        /** 組成方塊位置對應的桌子控制點。 */
        val parts = mutableMapOf<BlockPos, TableControllerRef>()

        /** 控制方塊位置對應的桌子 UUID。 */
        val controllers = mutableMapOf<BlockPos, Uuid>()

        override fun isTablePart(state: BlockState): Boolean = state === TABLE_PART

        override fun controllerOf(world: ServerLevel, pos: BlockPos, state: BlockState): TableControllerRef? = parts[pos]?.takeIf { controllers[it.pos] == it.tableId }

        override fun isController(world: ServerLevel, controllerPos: BlockPos, tableId: Uuid): Boolean = controllers[controllerPos] == tableId
    }

    /** 記錄搜尋與清除位置的世界實體清除；不回傳任何實體。 */
    private class RecordingWorldEntityClearer : TableWorldEntityClearer {
        /** 搜尋過的控制點位置，依呼叫順序。 */
        val searchedAt = mutableListOf<BlockPos>()

        /** 清除過的控制點位置，依呼叫順序。 */
        val clearedAt = mutableListOf<BlockPos>()

        override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = emptyList<Entity>().also { searchedAt += controllerPos }

        override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = 0.also { clearedAt += controllerPos }
    }

    private companion object {
        init {
            MinecraftTestBootstrap.ensure()
        }

        /** 登記中的桌子控制點。 */
        val CURRENT_POS = BlockPos(0, 64, 0)

        /** 同 UUID 過期副本的控制點。 */
        val STALE_POS = BlockPos(4, 64, 0)

        /** 測試中代表桌子組成方塊的狀態。 */
        val TABLE_PART: BlockState = Blocks.STONE.defaultBlockState()
    }
}
