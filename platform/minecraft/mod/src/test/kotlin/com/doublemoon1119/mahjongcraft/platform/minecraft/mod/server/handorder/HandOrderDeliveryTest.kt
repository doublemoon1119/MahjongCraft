package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.UUID
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/** [HandOrderDelivery] 的寫入檢查、授權、宣告前後的交付、回收與裁剪。 */
class HandOrderDeliveryTest {
    /** 記錄送出的封包。 */
    private val transport = RecordingTransport()

    /** 伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 目前的伺服器。 */
    private val serverHolder = ServerHolder().apply { set(server) }

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性與收件記錄。 */
    private val tableStateDelivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 紀錄。 */
    private val logs = HandOrderLogs()

    /** 受測物件。 */
    private val delivery = HandOrderDelivery(logs, store, tableStateDelivery, connections, serverHolder, bundledNetworkJson()).also(connections::addListener)

    /** 測試桌。 */
    private val venueId = Uuid.random().also(environment::addTable)

    /** 在場真人。 */
    private val playerId = Uuid.random()

    /** 另一位在場者。 */
    private val otherId = Uuid.random()

    /** 場次。 */
    private val matchId = Uuid.random()

    /** 每個測試使用新的記錄用收送方式，並讓桌子開始一場對局。 */
    @BeforeTest
    fun setUp() {
        ModPackets.install(transport)
        load(game(openingGeneration = 0L))
    }

    /** 已宣告的連線在寫入建立紀錄時收到即時開始的 reset 與項目。 */
    @Test
    fun `a write that creates the log reaches an announced player live`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)

        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(2))

        val reset = resets().single()
        assertEquals(false, reset.backfill)
        assertEquals(0L, reset.firstSequence)
        assertEquals(EPOCH, reset.epoch)
        assertEquals(listOf(0L, 1L), entryPayloads().map { it.sequence })
    }

    /** 宣告前的寫入只記下即時起點，宣告時從那裡開始送，標成即時開始。 */
    @Test
    fun `a player announced after a write starts from the first live entry`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val connection = join()
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(2))
        assertTrue(transport.sent.isEmpty())

        delivery.beginEpoch(connection, EPOCH)

        val reset = resets().single()
        assertEquals(false, reset.backfill)
        assertEquals(1L, reset.firstSequence)
        assertEquals(listOf(1L, 2L), entryPayloads().map { it.sequence })
    }

    /** 宣告時沒有即時起點的紀錄從第一個保留的項目補送。 */
    @Test
    fun `announcing without a live start backfills the whole log`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(2))
        val connection = join()

        delivery.beginEpoch(connection, EPOCH)

        assertEquals(true, resets().single().backfill)
        assertEquals(listOf(0L, 1L), entryPayloads().map { it.sequence })
    }

    /** 已有紀錄後的寫入附加到同一份紀錄，連線只收到新的項目。 */
    @Test
    fun `later writes append to the same log`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))

        delivery.write(source(), roundSerial = 1, entriesByPlayer = entries(1))

        assertEquals(1, resets().size)
        assertEquals(listOf(0L, 1L), entryPayloads().map { it.sequence })
    }

    /** 只送給在場真人自己的項目，旁人與 AI 都收不到。 */
    @Test
    fun `only the seated owner receives entries`() {
        load(game(openingGeneration = 0L, aiPlayerIds = setOf(otherId)))
        val other = join(otherId)
        delivery.beginEpoch(other, EPOCH)

        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(otherId to listOf(entry(1L))))

        assertTrue(transport.sent.isEmpty())
    }

    /** 寫入者的開局世代、載入代數或桌子來源已不是目前的權威狀態時不寫入。 */
    @Test
    fun `stale writers are rejected`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        val stale = source()

        advanceOpening()
        delivery.write(stale, roundSerial = 0, entriesByPlayer = entries(1))
        load(game(openingGeneration = 1L))
        delivery.write(source(openingGeneration = 1L).copy(loadGeneration = 0L), roundSerial = 0, entriesByPlayer = entries(1))
        val replacedTable = source(openingGeneration = 1L)
        environment.removeTable(venueId)
        environment.addTable(venueId)
        delivery.write(replacedTable, roundSerial = 0, entriesByPlayer = entries(1))

        assertNull(logs[venueId])
        assertTrue(transport.sent.isEmpty())
    }

    /** 同一個開局中較早一局的寫入在下一局之後才到時拒絕。 */
    @Test
    fun `an earlier round written after a later one is rejected`() {
        delivery.write(source(), roundSerial = 2, entriesByPlayer = entries(1))

        delivery.write(source(), roundSerial = 1, entriesByPlayer = entries(1))

        assertEquals(1L, checkNotNull(logs[venueId]).endSequence(playerId))
    }

    /** 新的開局建立新紀錄，連線先收到新紀錄的 reset。 */
    @Test
    fun `a new opening starts a new log`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        advanceOpening()

        delivery.write(source(openingGeneration = 1L), roundSerial = 0, entriesByPlayer = entries(1))

        val resets = resets()
        assertEquals(listOf(0L, 1L), resets.map { it.openingGeneration })
        assertTrue(resets[0].logId != resets[1].logId)
        assertEquals(false, resets[1].backfill)
    }

    /** 換開局後舊紀錄不再送出；同一次載入中換成別場時 tick 刪除紀錄。 */
    @Test
    fun `logs of a replaced opening are not sent and other matches are removed`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val connection = join()
        advanceOpening()

        delivery.beginEpoch(connection, EPOCH)
        assertTrue(transport.sent.isEmpty())
        runBlocking {
            store.update { state ->
                AuthoritativeStateUpdate(state = state.copy(games = mapOf(venueId to game(openingGeneration = 0L, matchId = Uuid.random()))), result = Unit)
            }
        }
        delivery.tick(now = 0L)

        assertNull(logs[venueId])
    }

    /** 授權恢復後由 tick 補送，每次至多一批封包。 */
    @Test
    fun `tick catches up an announced player in bounded batches`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        load(game(openingGeneration = 0L, playerIds = listOf(otherId, Uuid.random())))
        val loadGeneration = store.published.value.loadGeneration
        delivery.write(source().copy(loadGeneration = loadGeneration), roundSerial = 0, entriesByPlayer = entries(100))
        assertTrue(transport.sent.isEmpty())

        runBlocking { store.update { state -> AuthoritativeStateUpdate(state = state.copy(games = mapOf(venueId to game(openingGeneration = 0L))), result = Unit) } }
        delivery.tick(now = 0L)
        assertEquals(64, transport.sent.size)
        delivery.tick(now = 0L)

        assertEquals((0L until 100L).toList(), entryPayloads().map { it.sequence })
    }

    /** 裁剪只丟已被下一個生效項目取代的項目，並保留未宣告連線的即時起點之後的項目。 */
    @Test
    fun `trimming keeps unsettled entries and the live start`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(0L), entry(10L), entry(500L))))
        delivery.tick(now = 1_000L)
        val log = checkNotNull(logs[venueId])
        assertEquals(2L, log.firstSequence(playerId))

        join()
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(900L), entry(950L))))
        delivery.tick(now = 1_000L)
        assertEquals(2L, log.firstSequence(playerId))
        delivery.tick(now = 2_000L)

        assertEquals(3L, log.firstSequence(playerId))
    }

    /** 已開始收的連線暫時收不到時，未送的項目保留到恢復後接著送。 */
    @Test
    fun `entries stay for a player who temporarily cannot receive them`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        setSeated(seated = false)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(1L), entry(2L))))

        delivery.tick(now = 1_000L)
        assertEquals(1L, checkNotNull(logs[venueId]).firstSequence(playerId))
        setSeated(seated = true)
        delivery.tick(now = 1_000L)

        assertEquals(1, resets().size)
        assertEquals(listOf(0L, 1L, 2L), entryPayloads().map { it.sequence })
    }

    /** 寫入時收不到紀錄的未宣告連線不記即時起點，之後宣告時補送。 */
    @Test
    fun `a player who could not receive a write gets a backfill when announced`() {
        val connection = join()
        setSeated(seated = false)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        setSeated(seated = true)

        delivery.beginEpoch(connection, EPOCH)

        assertEquals(true, resets().single().backfill)
    }

    /** 同一場換了桌子來源：紀錄保留，舊來源的寫入被拒，下一筆寫入換上新來源後照常交付與補送。 */
    @Test
    fun `a replaced table source keeps the log`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        val other = join(otherId)
        delivery.beginEpoch(other, EPOCH)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(0L)), otherId to listOf(entry(0L))))
        val logId = checkNotNull(logs[venueId]).logId
        val old = source()
        environment.removeTable(venueId)
        environment.addTable(venueId)

        delivery.write(old, roundSerial = 0, entriesByPlayer = entries(1))
        delivery.tick(now = 0L)
        assertEquals(logId, checkNotNull(logs[venueId]).logId)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(otherId to listOf(entry(1L))))
        val rejoined = join()
        delivery.beginEpoch(rejoined, EPOCH)

        assertEquals(logId, checkNotNull(logs[venueId]).logId)
        assertEquals(listOf(0L, 1L), entryPayloads(otherId).map { it.sequence })
        assertEquals(listOf(0L, 0L), entryPayloads(playerId).map { it.sequence })
        assertEquals(listOf(false, true), resets(playerId).map { it.backfill })
    }

    /** 一個封包丟出例外時停在該項，其他收件者照常收到，下一次 tick 從該項接著送。 */
    @Test
    fun `a failed packet is retried without disturbing other players`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        val other = join(otherId)
        delivery.beginEpoch(other, EPOCH)
        transport.failOnce(playerId, packetIndex = 1)

        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(0L), entry(1L)), otherId to listOf(entry(0L))))
        assertEquals(emptyList<Long>(), entryPayloads(playerId).map { it.sequence })
        assertEquals(listOf(0L), entryPayloads(otherId).map { it.sequence })
        delivery.tick(now = 0L)

        assertEquals(1, resets(playerId).size)
        assertEquals(listOf(0L, 1L), entryPayloads(playerId).map { it.sequence })
    }

    /** 宣告時的 reset 送出失敗後，重試沿用即時起點，不改成從頭補送。 */
    @Test
    fun `a failed first reset keeps the live start`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val connection = join()
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(5L))))
        transport.failOnce(playerId, packetIndex = 0)

        delivery.beginEpoch(connection, EPOCH)
        assertTrue(transport.sent.isEmpty())
        delivery.tick(now = 0L)

        val reset = resets().single()
        assertEquals(false, reset.backfill)
        assertEquals(1L, reset.firstSequence)
        assertEquals(listOf(1L), entryPayloads().map { it.sequence })
    }

    /** reset 還沒送出時暫時收不到紀錄，起點之後的項目仍保留，恢復後完整送出。 */
    @Test
    fun `entries stay for a player whose first reset is still pending`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        transport.failOnce(playerId, packetIndex = 0)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(2))
        setSeated(seated = false)

        delivery.tick(now = 1_000L)
        assertEquals(0L, checkNotNull(logs[venueId]).firstSequence(playerId))
        setSeated(seated = true)
        delivery.tick(now = 1_000L)

        assertEquals(listOf(false), resets().map { it.backfill })
        assertEquals(listOf(0L, 1L), entryPayloads().map { it.sequence })
    }

    /** 從未能收到紀錄的已宣告連線不保護項目；之後能收到時從當時第一個保留的項目補送。 */
    @Test
    fun `a player who never could receive a log does not hold back trimming`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        setSeated(seated = false)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(0L), entry(10L), entry(20L))))

        delivery.tick(now = 1_000L)
        assertEquals(2L, checkNotNull(logs[venueId]).firstSequence(playerId))
        setSeated(seated = true)
        delivery.tick(now = 1_000L)

        val reset = resets().single()
        assertEquals(true, reset.backfill)
        assertEquals(2L, reset.firstSequence)
        assertEquals(listOf(2L), entryPayloads().map { it.sequence })
    }

    /** 宣告當下暫時收不到時，即時起點仍轉成進度，恢復後照即時開始送。 */
    @Test
    fun `a live start survives announcing while the player cannot receive the log`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val connection = join()
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(5L))))
        setSeated(seated = false)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(6L))))

        delivery.beginEpoch(connection, EPOCH)
        delivery.tick(now = 1_000L)
        assertEquals(1L, checkNotNull(logs[venueId]).firstSequence(playerId))
        setSeated(seated = true)
        delivery.tick(now = 1_000L)

        val reset = resets().single()
        assertEquals(false, reset.backfill)
        assertEquals(1L, reset.firstSequence)
        assertEquals(listOf(1L, 2L), entryPayloads().map { it.sequence })
    }

    /** 兩位在場真人各自只收到自己的項目。 */
    @Test
    fun `each seated player receives only their own entries`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        val other = join(otherId)
        delivery.beginEpoch(other, EPOCH)

        delivery.write(source(), roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(0L)), otherId to listOf(entry(0L), entry(1L))))

        assertEquals(listOf(0L), entryPayloads(playerId).map { it.sequence })
        assertEquals(listOf(0L, 1L), entryPayloads(otherId).map { it.sequence })
    }

    /** 同一次載入中換成別場後，舊場的寫入被拒。 */
    @Test
    fun `a write of a replaced match is rejected`() {
        val stale = source()
        runBlocking {
            store.update { state ->
                AuthoritativeStateUpdate(state = state.copy(games = mapOf(venueId to game(openingGeneration = 0L, matchId = Uuid.random()))), result = Unit)
            }
        }

        delivery.write(stale, roundSerial = 0, entriesByPlayer = entries(1))

        assertNull(logs[venueId])
    }

    /** 換線後舊連線的狀態作廢，新連線宣告時重新補送。 */
    @Test
    fun `a replaced connection loses its state`() {
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val old = join()
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val current = join()

        delivery.beginEpoch(old, EPOCH)
        assertTrue(transport.sent.isEmpty())
        delivery.beginEpoch(current, EPOCH)

        assertEquals(true, resets().single().backfill)
    }

    /** 桌子移除只刪除仍屬於被移除來源的紀錄。 */
    @Test
    fun `removing a table clears only its own log`() {
        val removed = checkNotNull(tableStateDelivery.capture(venueId))
        environment.removeTable(venueId)
        environment.addTable(venueId)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))

        delivery.clear(removed)
        assertTrue(logs[venueId] != null)
        delivery.clear(checkNotNull(tableStateDelivery.capture(venueId)))

        assertNull(logs[venueId])
    }

    /** 同 ID 換成新對局：新對局不沿用舊紀錄，舊移除之後才送到也不清掉新紀錄，新紀錄的項目照常交付。 */
    @Test
    fun `a committed removal delivered after the same ID starts a new match leaves the new log alone`() {
        val connection = join()
        delivery.beginEpoch(connection, EPOCH)
        delivery.write(source(), roundSerial = 0, entriesByPlayer = entries(1))
        val oldLogId = checkNotNull(logs[venueId]).logId
        val removed = checkNotNull(tableStateDelivery.capture(venueId))
        assertTrue(tableStateDelivery.beginRemoval(removed))
        environment.removeTable(venueId)
        assertTrue(tableStateDelivery.commitRemoval(removed))
        delivery.clear(removed)
        assertNull(logs[venueId])

        environment.addTable(venueId)
        val nextMatchId = Uuid.random()
        runBlocking {
            store.update { state ->
                AuthoritativeStateUpdate(state = state.copy(games = mapOf(venueId to game(openingGeneration = 0L, matchId = nextMatchId))), result = Unit)
            }
        }
        val next = checkNotNull(delivery.capture(tableStateDelivery.capture(venueId), nextMatchId, openingGeneration = 0L))
        delivery.write(next, roundSerial = 0, entriesByPlayer = entries(1))
        val newLogId = checkNotNull(logs[venueId]).logId
        assertTrue(newLogId != oldLogId, "The new match starts its own log")

        assertTrue(runBlocking { tableStateDelivery.sendRemoval(removed) {} })
        delivery.clear(removed)
        delivery.write(next, roundSerial = 0, entriesByPlayer = mapOf(playerId to listOf(entry(1L))))

        assertEquals(newLogId, checkNotNull(logs[venueId]).logId)
        assertEquals(listOf(0L, 0L, 1L), entryPayloads(playerId).map { it.sequence })
    }

    /**
     * 目前的寫入者身分。
     *
     * @param openingGeneration 開局世代。
     * @return 以目前桌子來源與載入代數捕捉的身分。
     */
    private fun source(openingGeneration: Long = 0L): HandOrderSource = checkNotNull(delivery.capture(tableStateDelivery.capture(venueId), matchId, openingGeneration))

    /**
     * 以新的載入代數讓桌子換成 [game]。
     *
     * @param game 桌子的對局。
     */
    private fun load(game: Game) = runBlocking { store.load(AuthoritativeStateSnapshot(games = mapOf(venueId to game))) }

    /**
     * 同一次載入中讓本人入座或改由 AI 操控。
     *
     * @param seated 本人是否為在場真人。
     */
    private fun setSeated(seated: Boolean) = runBlocking {
        val aiPlayerIds = if (seated) emptySet() else setOf(playerId)
        store.update { state ->
            AuthoritativeStateUpdate(state = state.copy(games = mapOf(venueId to game(openingGeneration = 0L, aiPlayerIds = aiPlayerIds))), result = Unit)
        }
    }

    /** 同一次載入中讓同一場進入下一個開局。 */
    private fun advanceOpening() = runBlocking {
        store.update { state ->
            val current = state.games.getValue(venueId)
            AuthoritativeStateUpdate(state = state.copy(games = mapOf(venueId to current.copy(openingGeneration = current.openingGeneration + 1))), result = Unit)
        }
    }

    /**
     * 建立桌子的對局。
     *
     * @param openingGeneration 開局世代。
     * @param matchId 場次。
     * @param playerIds 入座的玩家。
     * @param aiPlayerIds 由 AI 操控的玩家。
     * @return 對局。
     */
    private fun game(
        openingGeneration: Long,
        matchId: Uuid = this.matchId,
        playerIds: List<Uuid> = listOf(playerId, otherId),
        aiPlayerIds: Set<Uuid> = emptySet(),
    ): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            id = venueId,
            players = playerIds.zip(listOf(Wind.EAST, Wind.SOUTH)) { id, wind -> FakeMahjongPlayerFactory.create(id = id, initialSeat = wind) },
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchId = matchId,
        openingGeneration = openingGeneration,
        aiPlayerStrategyKeys = aiPlayerIds.associateWith { "test" },
    )

    /**
     * 本人的若干個項目。
     *
     * @param count 項目數。
     * @return 只有本人的項目。
     */
    private fun entries(count: Int): Map<Uuid, List<PrivateHandOrderEntry>> = mapOf(playerId to List(count) { entry(it.toLong()) })

    /**
     * 一個項目。
     *
     * @param effectiveAt 生效時間。
     * @return 空立牌的項目。
     */
    private fun entry(effectiveAt: Long) = PrivateHandOrderEntry(effectiveAt, PrivateHandOrder(standing = listOf(Uuid.random()), drawnId = null, unsortedIds = emptyList()))

    /**
     * 讓玩家以新的連線加入，取代先前的連線。
     *
     * @param id 玩家。
     * @return 新連線。
     */
    private fun join(id: Uuid = playerId): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(id, server)
        return MinecraftObserverConnection(WorldRuntimeTestSupport.connect(player, server), id).also(connections::connect)
    }

    /**
     * 送出的 reset。
     *
     * @param playerId 只取送給這位玩家的。null 時不限玩家。
     * @return 依送出順序的 reset。
     */
    private fun resets(playerId: Uuid? = null): List<HandOrderResetPayloadDto> = transport.decoded(MahjongChannels.handOrderReset.channelId, HandOrderResetPayloadDto.serializer(), playerId)

    /**
     * 送出的項目。
     *
     * @param playerId 只取送給這位玩家的。null 時不限玩家。
     * @return 依送出順序的項目。
     */
    private fun entryPayloads(playerId: Uuid? = null): List<HandOrderEntryPayloadDto> = transport.decoded(MahjongChannels.handOrderEntry.channelId, HandOrderEntryPayloadDto.serializer(), playerId)

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }

    /** 記錄送給玩家的封包。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家、頻道與內容。 */
        val sent = mutableListOf<Triple<UUID, ResourceLocation, String>>()

        /** 下一次失敗的收件玩家與該玩家的第幾個封包（從 0 起算，含之前送出的）。 */
        private var failure: Pair<UUID, Int>? = null

        /**
         * 讓玩家的某個封包丟出一次例外。
         *
         * @param playerId 收件玩家。
         * @param packetIndex 從現在起該玩家的第幾個封包（從 0 起算）。
         */
        fun failOnce(playerId: Uuid, packetIndex: Int) {
            failure = playerId.toJavaUuid() to sent.count { it.first == playerId.toJavaUuid() } + packetIndex
        }

        /**
         * 解出某個頻道送出的內容。
         *
         * @param channelId 頻道。
         * @param serializer 內容的序列化器。
         * @param playerId 只取送給這位玩家的內容。null 時不限玩家。
         * @return 依送出順序的內容。
         */
        fun <T> decoded(channelId: ResourceLocation, serializer: KSerializer<T>, playerId: Uuid?): List<T> = sent
            .filter { it.second == channelId && (playerId == null || it.first == playerId.toJavaUuid()) }
            .map { Json.decodeFromString(serializer, it.third) }

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 依收件玩家與送出順序模擬失敗；其他封包記下玩家、頻道與文字內容。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            val index = sent.count { it.first == player.uuid }
            if (failure == (player.uuid to index)) {
                failure = null
                error("Simulated send failure")
            }
            sent += Triple(player.uuid, channelId, buf.readUtf())
        }

        override fun registerServerReceiver(
            channelId: ResourceLocation,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }

    private companion object {
        /** 測試使用的同步輪次。 */
        const val EPOCH: Long = 7L
    }
}
