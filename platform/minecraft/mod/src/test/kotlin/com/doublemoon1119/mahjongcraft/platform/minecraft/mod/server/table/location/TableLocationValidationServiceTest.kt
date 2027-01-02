package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.entity.MahjongTableBlockEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.RecordingTableRemovalNotifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableCleanupQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.chunkPosOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.createTestAppCoroutineScope
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import net.minecraft.core.BlockPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.chunk.ChunkAccess
import net.minecraft.world.level.chunk.LevelChunk
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 桌子載入的登記與已登記位置的缺失確認。 */
class TableLocationValidationServiceTest {
    /**
     * 存檔還沒就緒時收集類入口收到一張桌子的方塊實體載入；到了登記的 tick 邊界，所在區塊已經卸載：不讀控制點、不寫位置索引。
     *
     * - 世界是空的物件，讀取控制點就會失敗，所以沒有例外代表沒有去讀。
     * - 區塊判斷被問過一次，代表這筆載入確實被消費，不是從沒排入。
     * - 區塊仍載入的對照由遊戲內自動測試的開服前載入涵蓋。
     */
    @Test
    fun `an early table load whose chunk unloaded before registration is not indexed`() {
        val server = WorldRuntimeTestSupport.server()
        val level = WorldRuntimeTestSupport.level(server)
        val locations = TableLocationRegistry()
        val service = TableLocationValidationService(
            locations = locations,
            cleanupService = WorldRuntimeTestSupport.allocate(OrphanedTableCleanupService::class.java),
            cleanupQueue = WorldRuntimeTestSupport.allocate(TableCleanupQueue::class.java),
            diceRollPresenter = unused(MahjongDiceRollPresenter::class.java),
            tileWallPresenter = unused(MahjongTileWallPresenter::class.java),
            playerAreaPresenter = unused(MahjongPlayerAreaPresenter::class.java),
            tablePropPresenter = unused(TablePropPresenter::class.java),
            tablePropRefreshQueue = TablePropRefreshQueue(),
            presentationClearer = { _, _, _, _ -> error("unused") },
            tableSources = TableSourceEvents.NONE,
        )
        val chunkChecks = mutableListOf<Pair<Int, Int>>()
        service.isChunkLoaded = { _, chunkX, chunkZ -> false.also { chunkChecks += chunkX to chunkZ } }
        val events = RecordingServerEvents()
        service.registerEvents(events)
        service.startSession(server)
        val table = WorldRuntimeTestSupport.allocate(MahjongTableBlockEntity::class.java)
        WorldRuntimeTestSupport.put(table, BlockEntity::class.java, "worldPosition", TABLE)

        events.blockEntityLoad.forEach { it(table, level) }
        repeat(2) { events.fire("tickEnd", server) }

        assertEquals(listOf((TABLE.x shr 4) to (TABLE.z shr 4)), chunkChecks)
        assertEquals(emptyMap(), locations.snapshot())
    }

    /** 儲存的位置在區塊載入後兩次確認都沒有桌子：移除政策下，這個 UUID 的房間被移除。 */
    @Test
    fun `a saved table that never registers is removed after confirmation`() = runTest {
        val fixture = ConfirmationFixture()
        fixture.loadChunk()
        repeat(3) { fixture.tick() }
        fixture.drain()

        assertNull(fixture.locations.get(fixture.tableId))
        assertNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertEquals(1, fixture.presentationClears)
    }

    /** 第一次確認與第二次確認之間，同 UUID 的桌子在別處登記：不清除舊位置的呈現，也不移除權威狀態。 */
    @Test
    fun `a table registered elsewhere between the two checks is kept`() = runTest {
        val fixture = ConfirmationFixture()
        fixture.loadChunk()
        repeat(2) { fixture.tick() }
        val moved = fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", TABLE.x + 64, TABLE.y, TABLE.z))
        fixture.tick()
        fixture.drain()

        assertSame(moved, fixture.locations.get(fixture.tableId))
        assertNotNull(fixture.store.snapshot().rooms[fixture.tableId])
        assertEquals(0, fixture.presentationClears)
    }

    /** 已登記位置的缺失確認：控制點始終找不到，呈現清除以呼叫次數記錄。 */
    private class ConfirmationFixture {
        /** 桌子 UUID。 */
        val tableId = Uuid.random()

        /** 房主。 */
        private val hostId = Uuid.random()

        /** 伺服器。 */
        private val server = WorldRuntimeTestSupport.server()

        /** 桌子所在的主世界。 */
        private val level = WorldRuntimeTestSupport.level(server).also {
            WorldRuntimeTestSupport.put(target = it, owner = Level::class.java, name = "dimension", value = Level.OVERWORLD)
        }

        /** 權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 位置索引，載入了儲存的位置。 */
        val locations = TableLocationRegistry()

        /** 依序執行權威清理的佇列。 */
        private val cleanupQueue = TableCleanupQueue(scope = createTestAppCoroutineScope(), dispatchers = TestCoroutineDispatchers())

        /** 呈現清除的次數。 */
        var presentationClears = 0

        /** 伺服器事件。 */
        private val events = RecordingServerEvents()

        init {
            locations.put(tableId, TableLocation("minecraft:overworld", TABLE.x, TABLE.y, TABLE.z))
            val configState = MinecraftServerConfigState(initialConfig = MinecraftServerConfig(orphanedTablePolicy = OrphanedTablePolicy.REMOVE_ALL))
            val service = TableLocationValidationService(
                locations = locations,
                cleanupService = OrphanedTableCleanupService(
                    authority = testServerSessionAuthority(store, PlayerMembershipRepositoryImpl()),
                    locations = locations,
                    configState = configState,
                    removalNotifier = RecordingTableRemovalNotifier(locations),
                    restoreDebts = TablePropRestoreDebts(),
                    presentation = FakeGamePresentationPublisher(),
                ),
                cleanupQueue = cleanupQueue,
                diceRollPresenter = zero(MahjongDiceRollPresenter::class.java),
                tileWallPresenter = zero(MahjongTileWallPresenter::class.java),
                playerAreaPresenter = zero(MahjongPlayerAreaPresenter::class.java),
                tablePropPresenter = zero(TablePropPresenter::class.java),
                tablePropRefreshQueue = TablePropRefreshQueue(),
                presentationClearer = { _, _, _, _ -> presentationClears++ },
                tableSources = TableSourceEvents.NONE,
            )
            service.isChunkLoaded = { _, _, _ -> true }
            service.hasExpectedTable = { _, _ -> false }
            service.registerEvents(events)
            service.startSession(server)
        }

        /** 載入這個 UUID 的房間，再讓桌子所在的區塊載入。 */
        suspend fun loadChunk() {
            store.load(
                state = AuthoritativeStateSnapshot(
                    rooms = mapOf(tableId to Room(id = tableId, hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))),
                ),
            )
            val chunk = WorldRuntimeTestSupport.allocate(LevelChunk::class.java)
            WorldRuntimeTestSupport.put(target = chunk, owner = ChunkAccess::class.java, name = "chunkPos", value = chunkPosOf(TABLE))
            events.chunkLoad.forEach { it(level, chunk) }
        }

        /** 結束一個伺服器 tick。 */
        fun tick() = events.fire("tickEnd", server)

        /** 等待這張桌子已排入的權威清理完成。 */
        suspend fun drain() {
            cleanupQueue.submit(tableId = tableId, description = "test drain") {}.join()
        }

        /**
         * 建立所有方法都回傳 0 的清除實作。
         *
         * @param T 介面型別。
         * @param type 介面。
         * @return 回傳 0 的實作。
         */
        private fun <T> zero(type: Class<T>): T = type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ -> 0 })
    }

    /**
     * 建立一個不會被呼叫的介面實作。
     *
     * @param T 介面型別。
     * @param type 介面。
     * @return 任何呼叫都會失敗的實作。
     */
    private fun <T> unused(type: Class<T>): T = type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> error("${method.name} is not used in this test") })

    private companion object {
        /** 桌子控制點的位置，跨在非原點的區塊。 */
        val TABLE: BlockPos = BlockPos(37, 64, -20)
    }
}
