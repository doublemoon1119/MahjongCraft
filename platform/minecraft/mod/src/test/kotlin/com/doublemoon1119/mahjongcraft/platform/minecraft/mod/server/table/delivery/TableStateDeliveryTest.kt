package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScopeImpl
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ZeroMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.BroadcastTableRemovalNotifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableRemovalNotification
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證桌況交付在來源移除、重建與伺服器切換期間不會送出過期內容。 */
@OptIn(ExperimentalCoroutinesApi::class)
class TableStateDeliveryTest {
    /** 有效桌子可在指定主執行緒調度器完成一次送出。 */
    @Test
    fun `valid delivery runs on the main dispatcher`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val sent = mutableListOf<String>()

        val delivered = prepareAndSend(fixture, ticket, { "current" }) { sent += it }
        advanceUntilIdle()

        assertTrue(delivered)
        assertEquals(listOf("current"), sent)
    }

    /** 準備內容暫停期間來源被移除時，不送出舊快照。 */
    @Test
    fun `removed entry while preparing does not send old snapshot`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val sent = mutableListOf<String>()
        var releasePreparation = false

        val job = async {
            fixture.delivery.prepareAndSend(ticket = ticket, prepare = {
                while (!releasePreparation) yield()
                "old"
            }) { sent += it }
        }
        fixture.environment.removeTable(fixture.tableId)
        releasePreparation = true
        advanceUntilIdle()
        job.await()

        assertTrue(sent.isEmpty())
    }

    /** 捕捉後桌子已刪除時，預設排程來源也不得送出內容。 */
    @Test
    fun `deleted source after capture skips queued delivery`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        fixture.environment.removeTable(fixture.tableId)
        val sent = mutableListOf<String>()

        val delivered = prepareAndSend(fixture, ticket, { "old" }) { sent += it }
        advanceUntilIdle()

        assertFalse(delivered)
        assertTrue(sent.isEmpty())
    }

    /** 只開始清理、還沒確定的移除不送出；確定之後才送出。 */
    @Test
    fun `an uncommitted removal is not sent`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(ticket))
        fixture.environment.removeTable(fixture.tableId)
        val sent = mutableListOf<Unit>()

        assertFalse(sendRemoval(fixture, ticket) { sent += Unit })
        assertTrue(fixture.delivery.commitRemoval(ticket))
        assertTrue(sendRemoval(fixture, ticket) { sent += Unit })

        assertEquals(1, sent.size)
    }

    /** 開始清理標記已釋放或換了工作階段時，不能確定移除。 */
    @Test
    fun `a removal commits only while its cleanup marker is current`() = runTest {
        val fixture = Fixture(this)
        val released = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(released))
        fixture.delivery.finishRemoval(released)
        assertFalse(fixture.delivery.commitRemoval(released))

        val ticket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(ticket))
        fixture.environment.removeTable(fixture.tableId)
        fixture.environment.sessionId = Uuid.random()
        assertFalse(fixture.delivery.commitRemoval(ticket))
        assertFalse(fixture.delivery.hasCommittedRemoval(fixture.tableId))
    }

    /** 移除與交付共用同一序列時，移除完成後不會再送出舊內容。 */
    @Test
    fun `removal sequence never sends after source is removed`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(ticket))
        fixture.environment.removeTable(fixture.tableId)
        assertTrue(fixture.delivery.commitRemoval(ticket))
        val sent = mutableListOf(Unit)

        val delivered = sendRemoval(fixture, ticket) { sent += Unit }
        advanceUntilIdle()

        assertTrue(delivered)
        assertEquals(2, sent.size)
        assertFalse(fixture.delivery.isCurrent(ticket))
    }

    /** 同桌以相同 revision 建立新來源時，尚未確定的舊移除票據不能送出，也不阻擋新來源。 */
    @Test
    fun `new entry with reused revision rejects an uncommitted old removal`() = runTest {
        val fixture = Fixture(this)
        val oldTicket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(oldTicket))
        fixture.environment.removeTable(fixture.tableId)
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)

        assertFalse(fixture.delivery.isCurrent(oldTicket))
        val newTicket = fixture.capture()
        val sent = mutableListOf<String>()
        assertTrue(prepareAndSend(fixture, newTicket, { "new" }) { sent += it })
        advanceUntilIdle()

        assertEquals(listOf("new"), sent)
        assertFalse(sendRemoval(fixture, oldTicket) {})
    }

    /** 伺服器切換後，舊 session 的票據不能再交付。 */
    @Test
    fun `old ticket is rejected after session changes`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        fixture.environment.sessionId = Uuid.random()
        fixture.environment.removeTable(fixture.tableId)

        assertFalse(fixture.delivery.beginRemoval(ticket))
        assertFalse(prepareAndSend(fixture, ticket, { "old" }) {})
        advanceUntilIdle()
    }

    /** 送出失敗或取消後，交付鎖仍可讓另一張桌子繼續送出。 */
    @Test
    fun `failure and cancellation release the delivery mutex`() = runTest {
        val fixture = Fixture(this)
        val first = fixture.capture()
        val secondId = Uuid.random()
        fixture.environment.addTable(secondId)
        val second = fixture.delivery.capture(secondId) ?: error("second ticket missing")

        var failed = false
        try {
            prepareAndSend(fixture, first, { "first" }) { error("send failed") }
        } catch (_: IllegalStateException) {
            // 預期第一次送出失敗；鎖應在例外後釋放。
            failed = true
        }
        assertTrue(failed)
        assertTrue(prepareAndSend(fixture, second, { "second" }) {})

        var cancelled = false
        try {
            prepareAndSend(fixture, first, { "first" }) { throw CancellationException("cancel") }
        } catch (_: CancellationException) {
            // 預期取消向外傳遞；鎖仍應可供下一筆工作使用。
            cancelled = true
        }
        assertTrue(cancelled)
        assertTrue(prepareAndSend(fixture, second, { "second" }) {})
    }

    /** 舊票據結束清理時，不清除同桌後來開始的清理標記。 */
    @Test
    fun `finishing old ticket does not clear newer removal`() = runTest {
        val fixture = Fixture(this)
        val oldTicket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(oldTicket))
        fixture.environment.removeTable(fixture.tableId)
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val newTicket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(newTicket))

        fixture.delivery.finishRemoval(oldTicket)
        fixture.environment.removeTable(fixture.tableId)

        assertTrue(fixture.delivery.commitRemoval(newTicket), "The newer cleanup marker stays and can be committed")
    }

    /** 有效來源經記錄通道送出時記下收件連線；確定移除後取出記錄，記錄隨即清空。 */
    @Test
    fun `recorded delivery remembers the connection until removal takes it`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val connection = fixture.connect(Uuid.random())
        val sent = mutableListOf<String>()

        assertTrue(fixture.delivery.sendRecorded(ticket, connection) { sent += "marker" })
        fixture.commit(ticket)

        assertEquals(listOf("marker"), sent)
        assertEquals(setOf(connection), fixture.delivery.takeRecordedRecipients(ticket))
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 玩家離線時立即捨棄那條連線的收件記錄，其他連線的記錄保留。 */
    @Test
    fun `a disconnected connection is dropped from the recorded recipients`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val leaving = fixture.connect(Uuid.random())
        val staying = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(ticket, leaving) {})
        assertTrue(fixture.delivery.sendRecorded(ticket, staying) {})

        fixture.delivery.forgetConnectionOf(leaving.listener.player)
        fixture.commit(ticket)

        assertEquals(setOf(staying), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 位置條目修正後，舊條目的收件記錄留給同桌新條目的移除，不論新條目之後有沒有再送過內容。 */
    @Test
    fun `records of a corrected location reach the removal of the new entry`() = runTest {
        val fixture = Fixture(this)
        val first = fixture.connect(Uuid.random())
        val second = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(fixture.capture(), first) {})
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val corrected = fixture.capture()
        assertTrue(fixture.delivery.sendRecorded(corrected, second) {})
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val latest = fixture.capture()

        fixture.commit(latest)

        assertEquals(setOf(first, second), fixture.delivery.takeRecordedRecipients(latest))
    }

    /** 中間的條目從未送出時，最早條目的記錄仍隨最後條目的第一次記錄併入，並在它移除時取出。 */
    @Test
    fun `records skip an intermediate entry that never sent`() = runTest {
        val fixture = Fixture(this)
        val first = fixture.connect(Uuid.random())
        val second = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(fixture.capture(), first) {})
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val latest = fixture.capture()
        assertTrue(fixture.delivery.sendRecorded(latest, second) {})

        fixture.commit(latest)

        assertEquals(setOf(first, second), fixture.delivery.takeRecordedRecipients(latest))
    }

    /** 舊條目的移除取消後，它的記錄不再被保留，之後由同桌新條目的移除取出。 */
    @Test
    fun `records of a cancelled removal reach the removal of the entry that replaced it`() = runTest {
        val fixture = Fixture(this)
        val old = fixture.capture()
        val recipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(old, recipient) {})
        assertTrue(fixture.delivery.beginRemoval(old))
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val replacement = fixture.capture()

        fixture.delivery.finishRemoval(old)

        fixture.commit(replacement)
        assertEquals(setOf(recipient), fixture.delivery.takeRecordedRecipients(replacement))
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(old))
    }

    /** 舊條目已開始清理時，它的記錄不併入同桌修正後的新條目；清理取消後兩者的記錄都留給新條目的移除。 */
    @Test
    fun `an entry being removed keeps its own records until the cleanup is cancelled`() = runTest {
        val fixture = Fixture(this)
        val old = fixture.capture()
        val oldRecipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(old, oldRecipient) {})
        assertTrue(fixture.delivery.beginRemoval(old))
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val replacement = fixture.capture()
        val newRecipient = fixture.connect(Uuid.random())

        assertTrue(fixture.delivery.sendRecorded(replacement, newRecipient) {})
        fixture.delivery.finishRemoval(old)
        fixture.commit(replacement)

        assertEquals(setOf(oldRecipient, newRecipient), fixture.delivery.takeRecordedRecipients(replacement))
    }

    /**
     * 確定移除後同 ID 以相同位置與 revision 重新登記：兩個條目值相等但不是同一個物件。舊來源不能再送出內容，舊移除只取走自己的
     * 收件者；新登記的收件者留給新登記自己的移除。
     */
    @Test
    fun `a value equal registration after a committed removal keeps its own recipients`() = runTest {
        val fixture = Fixture(this)
        val old = fixture.capture()
        val oldRecipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(old, oldRecipient) {})
        fixture.commit(old)
        fixture.environment.addTable(fixture.tableId)
        val replacement = fixture.capture()
        val newRecipient = fixture.connect(Uuid.random())
        val sent = mutableListOf<String>()

        assertEquals(old.entry, replacement.entry)
        assertNotSame(old.entry, replacement.entry)
        assertFalse(fixture.delivery.sendRecorded(old, newRecipient) { sent += "old" })
        assertTrue(fixture.delivery.sendRecorded(replacement, newRecipient) { sent += "new" })
        assertTrue(sendRemoval(fixture, old) { assertEquals(setOf(oldRecipient), fixture.delivery.takeRecordedRecipients(old)) })
        fixture.delivery.settleRemoval(old)
        fixture.commit(replacement)

        assertEquals(listOf("new"), sent)
        assertEquals(setOf(newRecipient), fixture.delivery.takeRecordedRecipients(replacement))
    }

    /** 同桌較新的確定取代較舊的：舊移除不再送出，它尚未送出的收件者轉交給新的移除。 */
    @Test
    fun `a newer commit takes over an older committed removal`() = runTest {
        val fixture = Fixture(this)
        val first = fixture.capture()
        val firstRecipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(first, firstRecipient) {})
        fixture.commit(first)
        fixture.environment.addTable(fixture.tableId)
        val second = fixture.capture()
        val secondRecipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(second, secondRecipient) {})

        fixture.commit(second)

        assertFalse(fixture.delivery.isRemovalCommitted(first))
        assertTrue(fixture.delivery.isRemovalCommitted(second))
        assertNull(fixture.delivery.removalTicket(fixture.tableId, first.requestId))
        assertFalse(sendRemoval(fixture, first) {})
        assertEquals(setOf(firstRecipient, secondRecipient), fixture.delivery.takeRecordedRecipients(second))
    }

    /** 完成失效請求時釋放自己的確定與保留集合；已被取代的舊請求完成時不釋放較新的確定。 */
    @Test
    fun `settling releases only its own committed removal`() = runTest {
        val fixture = Fixture(this)
        val first = fixture.capture()
        fixture.commit(first)
        fixture.environment.addTable(fixture.tableId)
        val second = fixture.capture()
        val recipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(second, recipient) {})
        fixture.commit(second)

        fixture.delivery.settleRemoval(first)
        assertTrue(fixture.delivery.hasCommittedRemoval(fixture.tableId))
        assertTrue(fixture.delivery.isRemovalCommitted(second))

        fixture.delivery.settleRemoval(second)
        assertFalse(fixture.delivery.hasCommittedRemoval(fixture.tableId))
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(second))
    }

    /** 沒送到的收件者放回保留集合，留給同一張票據重試；票據不再是已確定的移除時不放回。 */
    @Test
    fun `undelivered recipients are restored only while the removal is committed`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val recipient = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(ticket, recipient) {})
        fixture.commit(ticket)

        val taken = fixture.delivery.takeRecordedRecipients(ticket)
        fixture.delivery.restoreRecordedRecipients(ticket, taken)
        assertEquals(setOf(recipient), fixture.delivery.takeRecordedRecipients(ticket))

        fixture.delivery.settleRemoval(ticket)
        fixture.delivery.restoreRecordedRecipients(ticket, taken)
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 已確定移除的保留集合也在玩家離線時捨棄那條連線。 */
    @Test
    fun `a disconnected connection is dropped from a committed reservation`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val leaving = fixture.connect(Uuid.random())
        val staying = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(ticket, leaving) {})
        assertTrue(fixture.delivery.sendRecorded(ticket, staying) {})
        fixture.commit(ticket)

        fixture.delivery.forgetConnectionOf(leaving.listener.player)

        assertEquals(setOf(staying), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 移除成功送出後才通知登記的動作；送出失敗或沒通過確認時不通知。 */
    @Test
    fun `removal listeners run only after a successful send`() = runTest {
        val fixture = Fixture(this)
        val delivered = mutableListOf<TableStateTicket>()
        fixture.delivery.onRemovalDelivered { delivered += it }
        val ticket = fixture.capture()
        assertTrue(fixture.delivery.beginRemoval(ticket))
        fixture.environment.removeTable(fixture.tableId)

        assertFalse(sendRemoval(fixture, ticket) {})
        assertTrue(fixture.delivery.commitRemoval(ticket))
        assertFailsWith<IllegalStateException> { sendRemoval(fixture, ticket) { error("enqueue failed") } }
        assertEquals(emptyList(), delivered)

        assertTrue(sendRemoval(fixture, ticket) {})
        assertEquals(listOf(ticket), delivered)
    }

    /** 玩家換線後，下一次記錄捨棄舊連線；新連線會重新開始同步，不需要為舊連線通知。 */
    @Test
    fun `recording drops connections that were replaced`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val playerId = Uuid.random()
        assertTrue(fixture.delivery.sendRecorded(ticket, fixture.connect(playerId)) {})
        val current = fixture.connect(playerId)
        val other = fixture.connect(Uuid.random())

        assertTrue(fixture.delivery.sendRecorded(ticket, other) {})

        fixture.commit(ticket)
        assertEquals(setOf(other), fixture.delivery.takeRecordedRecipients(ticket))
        assertFalse(current in fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 取消的移除只釋放標記：收件記錄仍保留給之後真正的移除，原來源也恢復送出。 */
    @Test
    fun `a cancelled removal keeps the recorded recipients and reopens the source`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val connection = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(ticket, connection) {})
        assertTrue(fixture.delivery.beginRemoval(ticket))

        fixture.delivery.finishRemoval(ticket)

        assertTrue(fixture.delivery.sendRecorded(ticket, connection) {})
        fixture.commit(ticket)
        assertEquals(setOf(connection), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 開始移除之後，原來源的記錄通道不再送出，也不再新增收件者。 */
    @Test
    fun `recorded delivery after removal began is rejected`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val connection = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.beginRemoval(ticket))
        val sent = mutableListOf<String>()

        assertFalse(fixture.delivery.sendRecorded(ticket, connection) { sent += "late" })

        assertTrue(sent.isEmpty())
        fixture.environment.removeTable(fixture.tableId)
        assertTrue(fixture.delivery.commitRemoval(ticket))
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 玩家換線後，舊連線不再收件也不被記錄。 */
    @Test
    fun `recorded delivery to a replaced connection is rejected`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val playerId = Uuid.random()
        val old = fixture.connect(playerId)
        fixture.connect(playerId)
        val sent = mutableListOf<String>()

        assertFalse(fixture.delivery.sendRecorded(ticket, old) { sent += "stale" })

        assertTrue(sent.isEmpty())
        fixture.commit(ticket)
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(ticket))
    }

    /** 同桌以相同 revision 換成新條目後，舊條目產生的內容不送出，也不寫進新條目的收件記錄。 */
    @Test
    fun `content from a replaced entry is neither sent nor recorded for the new entry`() = runTest {
        val fixture = Fixture(this)
        val oldEntry = fixture.capture().entry
        fixture.environment.locations.clear()
        fixture.environment.addTable(fixture.tableId)
        val newTicket = fixture.capture()
        val connection = fixture.connect(Uuid.random())
        val oldTicket = assertNotNull(fixture.delivery.ticketFor(oldEntry))
        val sent = mutableListOf<String>()

        assertFalse(fixture.delivery.sendRecorded(oldTicket, connection) { sent += "old" })

        assertTrue(sent.isEmpty())
        fixture.commit(newTicket)
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(newTicket))
    }

    /** 換伺服器工作階段後，舊工作階段的保留集合取不出來；清除後保留集合與確定都不存在。 */
    @Test
    fun `recorded recipients belong to their session`() = runTest {
        val fixture = Fixture(this)
        val ticket = fixture.capture()
        val connection = fixture.connect(Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(ticket, connection) {})
        fixture.commit(ticket)

        fixture.environment.sessionId = Uuid.random()
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(ticket))
        assertFalse(fixture.delivery.isRemovalCommitted(ticket))
        assertNull(fixture.delivery.ticketFor(ticket.entry)?.takeIf { it.sessionId == ticket.sessionId })

        fixture.environment.sessionId = ticket.sessionId
        fixture.delivery.clearAll()
        assertEquals(emptySet(), fixture.delivery.takeRecordedRecipients(ticket))
        assertFalse(fixture.delivery.hasCommittedRemoval(fixture.tableId))
    }

    /** 真實清理服務與 notifier 串接時，位置先移除仍會交付失效通知，且舊桌況不會延遲送出。 */
    @Test
    fun `cleanup delivers removal after location index disappears`() = runTest {
        val dispatchers = TestDispatchers(this)
        val environment = FakeTableStateDeliveryEnvironment()
        val tableId = Uuid.random()
        val entry = environment.addTable(tableId)
        val store = AuthoritativeStateStore()
        val trackingObserverId = Uuid.random()
        environment.trackingObserverIds = setOf(trackingObserverId)
        val connections = ObserverConnectionRegistry()
        val tracking = connectObserver(connections, trackingObserverId)
        val delivery = TableStateDelivery(dispatchers, environment, connections)
        val sender = RecordingObserverViewSender(delivery)
        val replicator = ObserverViewReplicator(
            store = store,
            projector = { _, _, _, _ -> ObserverView.HIDDEN },
            decisionProjector = promptlessDecisionProjector(),
            timerSource = NoTimerSampleSource(),
            clock = ZeroMonotonicClock,
            audience = EmptyObserverAudienceSource(connections),
            sender = sender,
        )
        val scope = AppCoroutineScopeImpl(dispatchers)
        val notifier = BroadcastTableRemovalNotifier(
            delivery = delivery,
            environment = environment,
            replicator = replicator,
            connections = connections,
            holders = TableInteractionHolders(ServerHolder(), connections, delivery),
            scope = scope,
            dispatchers = dispatchers,
            handOrders = HandOrderDelivery(HandOrderLogs(), AuthoritativeStateStore(), delivery, connections, ServerHolder(), bundledNetworkJson()),
        )
        val service = OrphanedTableCleanupService(
            authority = testServerSessionAuthority(store, PlayerMembershipRepositoryImpl()),
            locations = environment.locations,
            configState = MinecraftServerConfigState(
                initialConfig = MinecraftServerConfig(orphanedTablePolicy = OrphanedTablePolicy.REMOVE_ALL),
            ),
            removalNotifier = notifier,
            restoreDebts = TablePropRestoreDebts(),
            presentation = FakeGamePresentationPublisher(),
        )

        val oldTicket = delivery.capture(tableId) ?: error("table ticket missing")
        val resumePreparation = CompletableDeferred<Unit>()
        var staleSnapshotSent = false
        val delayedSnapshot = async {
            delivery.prepareAndSend(
                ticket = oldTicket,
                prepare = {
                    resumePreparation.await()
                    Unit
                },
                send = { staleSnapshotSent = true },
            )
        }
        runCurrent()
        val result = service.cleanupMissing(entry)
        resumePreparation.complete(Unit)
        advanceUntilIdle()
        scope.cancel()

        assertFalse(delayedSnapshot.await())
        assertFalse(staleSnapshotSent)
        assertEquals(OrphanedTableCleanupResult.REMOVED_LOCATION, result)
        assertNull(environment.locations.get(tableId))
        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(tableId to tracking), sender.invalidated)
    }

    /**
     * 移除通知送給追蹤者、收件記錄中的連線與額外捕捉的玩家；已換掉的連線改由新連線依自身資格收到。
     * 同一條連線上，記錄式送出的內容排在移除通知之前，開始移除之後的內容不再排入。確定移除時刪除這個來源的手牌排列紀錄。
     */
    @Test
    fun `removal reaches trackers recorded recipients and extra players on their current connections`() = runTest {
        val dispatchers = TestDispatchers(this)
        val environment = FakeTableStateDeliveryEnvironment()
        val tableId = Uuid.random()
        environment.addTable(tableId)
        val connections = ObserverConnectionRegistry()
        val trackerId = Uuid.random()
        val oldTracker = connectObserver(connections, trackerId)
        val recorded = connectObserver(connections, Uuid.random())
        val extraId = Uuid.random()
        val extra = connectObserver(connections, extraId)
        connectObserver(connections, Uuid.random())
        environment.trackingObserverIds = setOf(trackerId)
        val delivery = TableStateDelivery(dispatchers, environment, connections)
        val handOrderLogs = HandOrderLogs()
        val sender = RecordingObserverViewSender(delivery)
        val replicator = ObserverViewReplicator(
            store = AuthoritativeStateStore(),
            projector = { _, _, _, _ -> ObserverView.HIDDEN },
            decisionProjector = promptlessDecisionProjector(),
            timerSource = NoTimerSampleSource(),
            clock = ZeroMonotonicClock,
            audience = EmptyObserverAudienceSource(connections),
            sender = sender,
        )
        val scope = AppCoroutineScopeImpl(dispatchers)
        val notifier = BroadcastTableRemovalNotifier(
            delivery = delivery,
            environment = environment,
            replicator = replicator,
            connections = connections,
            holders = TableInteractionHolders(ServerHolder(), connections, delivery),
            scope = scope,
            dispatchers = dispatchers,
            handOrders = HandOrderDelivery(handOrderLogs, AuthoritativeStateStore(), delivery, connections, ServerHolder(), bundledNetworkJson()),
        )
        val notification = async { notifier.capture(tableId) }.also { advanceUntilIdle() }.await() ?: error("notification missing")
        assertTrue(delivery.sendRecorded(notification.ticket, recorded) { sender.queued += "old" to recorded })
        val handOrderEntry = PrivateHandOrderEntry(effectiveAt = 0L, order = PrivateHandOrder(standing = emptyList(), drawnId = null, unsortedIds = emptyList()))
        val handOrderSource = HandOrderSource(ticket = notification.ticket, loadGeneration = 0L, matchId = Uuid.random(), openingGeneration = 0L)
        assertNotNull(handOrderLogs.append(handOrderSource, roundSerial = 0, entriesByPlayer = mapOf(trackerId to listOf(handOrderEntry))))

        assertTrue(notifier.beginRemoval(notification))
        assertFalse(delivery.sendRecorded(notification.ticket, recorded) { sender.queued += "late" to recorded })
        environment.removeTable(tableId)
        val newTracker = connectObserver(connections, trackerId)
        notifier.completeRemoval(notification, removedPlayerIds = setOf(extraId))
        advanceUntilIdle()
        scope.cancel()

        assertEquals(setOf(newTracker, recorded, extra), sender.invalidated.map { it.second }.toSet())
        assertEquals(3, sender.invalidated.size)
        assertFalse(sender.invalidated.any { it.second === oldTracker })
        assertEquals(listOf("old", "removed"), sender.queued.filter { it.second === recorded }.map { it.first })
        assertNull(handOrderLogs[tableId])
    }

    /**
     * 確定移除後同 ID 立即重新登記時，舊移除仍送給舊收件者；新登記之後記錄的收件者不被舊移除取走，留給新登記自己的移除。
     */
    @Test
    fun `a committed removal is delivered after the same ID is registered again`() = runTest {
        val fixture = RemovalFixture(this)
        val old = fixture.beginRemovalOfRecordedTable()
        fixture.notifier.completeRemoval(old, removedPlayerIds = emptySet())
        fixture.environment.addTable(fixture.tableId)
        val replacement = async { fixture.notifier.capture(fixture.tableId) }.also { runCurrent() }.await() ?: error("notification missing")
        val newRecipient = connectObserver(fixture.connections, Uuid.random())
        assertTrue(fixture.delivery.sendRecorded(replacement.ticket, newRecipient) { fixture.sender.queued += "new" to newRecipient })
        advanceUntilIdle()
        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded), fixture.sender.invalidated)

        assertTrue(fixture.notifier.beginRemoval(replacement))
        fixture.environment.removeTable(fixture.tableId)
        fixture.notifier.completeRemoval(replacement, removedPlayerIds = emptySet())
        advanceUntilIdle()
        fixture.scope.cancel()

        assertEquals(
            expected = listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded, fixture.tableId to newRecipient),
            actual = fixture.sender.invalidated,
        )
        assertEquals(listOf("new", "removed"), fixture.sender.queued.filter { it.second === newRecipient }.map { it.first })
    }

    /** 確定移除時立即刪除這個來源的手牌排列紀錄，不等通知工作；通知工作被取消也一樣。 */
    @Test
    fun `committing a removal clears the hand order log without waiting for delivery`() = runTest {
        val fixture = RemovalFixture(this)
        val notification = fixture.beginRemovalOfRecordedTable()
        val handOrderEntry = PrivateHandOrderEntry(effectiveAt = 0L, order = PrivateHandOrder(standing = emptyList(), drawnId = null, unsortedIds = emptyList()))
        val source = HandOrderSource(ticket = notification.ticket, loadGeneration = 0L, matchId = Uuid.random(), openingGeneration = 0L)
        assertNotNull(fixture.handOrderLogs.append(source, roundSerial = 0, entriesByPlayer = mapOf(Uuid.random() to listOf(handOrderEntry))))
        fixture.scope.cancel()

        fixture.notifier.completeRemoval(notification, removedPlayerIds = emptySet())

        assertNull(fixture.handOrderLogs[fixture.tableId])
    }

    /** 另一輪同步先取出移除通知時，通知者自己的那一輪沒有可交付的內容；票據仍保留到那一輪交付完成。 */
    @Test
    fun `the removal ticket waits for a round that claimed the notice first`() = runTest {
        val fixture = RemovalFixture(this)
        val notification = fixture.beginRemovalOfRecordedTable()

        fixture.notifier.completeRemoval(notification, removedPlayerIds = emptySet())
        // 這一輪立即取出通知，在主執行緒上排在通知者那一輪之後才交付。
        val claimedFirst = async(start = CoroutineStart.UNDISPATCHED) { fixture.replicator.replicate() }
        advanceUntilIdle()
        claimedFirst.await()
        fixture.scope.cancel()

        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded), fixture.sender.invalidated)
        assertNull(fixture.delivery.removalTicket(fixture.tableId, notification.ticket.requestId))
    }

    /** 通知者那一輪交付失敗時保留票據，等一段時間後自己以原票據重新送出移除通知。 */
    @Test
    fun `a failed removal round keeps the ticket and the notifier retries it later`() = runTest {
        val fixture = RemovalFixture(this)
        val notification = fixture.beginRemovalOfRecordedTable()
        fixture.sender.failNextInvalidation = true

        fixture.notifier.completeRemoval(notification, removedPlayerIds = emptySet())
        runCurrent()
        assertEquals(emptyList(), fixture.sender.invalidated)
        assertNotNull(fixture.delivery.removalTicket(fixture.tableId, notification.ticket.requestId))
        advanceUntilIdle()
        fixture.scope.cancel()

        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded), fixture.sender.invalidated)
        assertNull(fixture.delivery.removalTicket(fixture.tableId, notification.ticket.requestId))
    }

    /** 取出通知的另一輪被取消（例如關服時取消背景工作）時，通知者自己重新交付，不必等其他輪。 */
    @Test
    fun `the notifier delivers a removal that a cancelled round claimed`() = runTest {
        val fixture = RemovalFixture(this)
        val notification = fixture.beginRemovalOfRecordedTable()
        // 另一張桌子只用來佔住交付鎖。
        val otherTableId = Uuid.random().also(fixture.environment::addTable)
        val otherTicket = fixture.delivery.capture(otherTableId) ?: error("table ticket missing")
        val releaseDeliveryLock = CompletableDeferred<Unit>()
        val holder = async {
            fixture.delivery.prepareAndSend(ticket = otherTicket, prepare = { releaseDeliveryLock.await() }, send = {})
        }
        runCurrent()

        fixture.notifier.completeRemoval(notification, removedPlayerIds = emptySet())
        val background = launch(start = CoroutineStart.UNDISPATCHED) { fixture.replicator.replicate() }
        runCurrent()
        background.cancel()
        runCurrent()
        releaseDeliveryLock.complete(Unit)
        advanceUntilIdle()
        holder.await()
        fixture.scope.cancel()

        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded), fixture.sender.invalidated)
        assertNull(fixture.delivery.removalTicket(fixture.tableId, notification.ticket.requestId))
    }

    /** 交付失敗後同 ID 已重新登記：通知者稍後重試時，舊移除只送給舊收件者，新登記記下的收件者留給新登記自己的移除。 */
    @Test
    fun `a retried removal after the same ID is registered again leaves the new records alone`() = runTest {
        val fixture = RemovalFixture(this)
        val notification = fixture.beginRemovalOfRecordedTable()
        fixture.sender.failNextInvalidation = true
        fixture.notifier.completeRemoval(notification, removedPlayerIds = emptySet())
        runCurrent()
        assertEquals(emptyList(), fixture.sender.invalidated)

        val newRecipient = fixture.registerAgainWithRecipient()
        advanceUntilIdle()
        fixture.scope.cancel()

        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded), fixture.sender.invalidated)
        assertEquals(setOf(newRecipient), fixture.commitReplacementRemoval())
    }

    /** 取出通知的一輪被取消時同 ID 已重新登記：通知者重新交付舊移除，只送給舊收件者，不取走新登記的收件記錄。 */
    @Test
    fun `the notifier delivers a cancelled round's removal after the same ID is registered again`() = runTest {
        val fixture = RemovalFixture(this)
        val notification = fixture.beginRemovalOfRecordedTable()
        // 另一張桌子只用來佔住交付鎖。
        val otherTableId = Uuid.random().also(fixture.environment::addTable)
        val otherTicket = fixture.delivery.capture(otherTableId) ?: error("table ticket missing")
        val releaseDeliveryLock = CompletableDeferred<Unit>()
        val holder = async {
            fixture.delivery.prepareAndSend(ticket = otherTicket, prepare = { releaseDeliveryLock.await() }, send = {})
        }
        runCurrent()
        fixture.notifier.completeRemoval(notification, removedPlayerIds = emptySet())
        val background = launch(start = CoroutineStart.UNDISPATCHED) { fixture.replicator.replicate() }
        runCurrent()
        background.cancel()
        runCurrent()

        val newRecipient = fixture.registerAgainWithRecipient()
        releaseDeliveryLock.complete(Unit)
        advanceUntilIdle()
        holder.await()
        fixture.scope.cancel()

        assertEquals(listOf<Pair<Uuid, ObserverConnection>>(fixture.tableId to fixture.recorded), fixture.sender.invalidated)
        assertEquals(setOf(newRecipient), fixture.commitReplacementRemoval())
    }

    /**
     * 移除通知測試的環境：一張桌子、一位收過桌級資料的玩家、真實的同步與通知者。
     *
     * @property testScope 控制交付排程的測試作用域。
     */
    private class RemovalFixture(private val testScope: TestScope) {
        /** 主執行緒排程。 */
        val dispatchers = TestDispatchers(testScope)

        /** 桌子來源。 */
        val environment = FakeTableStateDeliveryEnvironment()

        /** 要移除的桌子。 */
        val tableId = Uuid.random().also(environment::addTable)

        /** 玩家目前的連線。 */
        val connections = ObserverConnectionRegistry()

        /** 收過這張桌子桌級資料的連線。 */
        val recorded = connectObserver(connections, Uuid.random())

        /** 桌況交付。 */
        val delivery = TableStateDelivery(dispatchers, environment, connections)

        /** 記錄移除通知的送出器。 */
        val sender = RecordingObserverViewSender(delivery)

        /** 本人手牌排列紀錄。 */
        val handOrderLogs = HandOrderLogs()

        /** 觀察者同步。 */
        val replicator = ObserverViewReplicator(
            store = AuthoritativeStateStore(),
            projector = { _, _, _, _ -> ObserverView.HIDDEN },
            decisionProjector = promptlessDecisionProjector(),
            timerSource = NoTimerSampleSource(),
            clock = ZeroMonotonicClock,
            audience = EmptyObserverAudienceSource(connections),
            sender = sender,
        )

        /** 通知者的工作作用域。 */
        val scope = AppCoroutineScopeImpl(dispatchers)

        /** 受測的通知者。 */
        val notifier = BroadcastTableRemovalNotifier(
            delivery = delivery,
            environment = environment,
            replicator = replicator,
            connections = connections,
            holders = TableInteractionHolders(ServerHolder(), connections, delivery),
            scope = scope,
            dispatchers = dispatchers,
            handOrders = HandOrderDelivery(handOrderLogs, AuthoritativeStateStore(), delivery, connections, ServerHolder(), bundledNetworkJson()),
        )

        /** 捕捉通知、讓 [recorded] 收過一次桌級資料，再開始移除並清掉桌子來源。 */
        suspend fun beginRemovalOfRecordedTable(): TableRemovalNotification {
            val notification = testScope.async { notifier.capture(tableId) }.also { testScope.advanceUntilIdle() }.await() ?: error("notification missing")
            assertTrue(delivery.sendRecorded(notification.ticket, recorded) {})
            assertTrue(notifier.beginRemoval(notification))
            environment.removeTable(tableId)
            return notification
        }

        /** 同 ID 重新登記，讓一位新玩家以新登記的來源收過一次記錄式送出。 */
        fun registerAgainWithRecipient(): MinecraftObserverConnection {
            environment.addTable(tableId)
            val ticket = delivery.capture(tableId) ?: error("table ticket missing")
            val recipient = connectObserver(connections, Uuid.random())
            assertTrue(delivery.sendRecorded(ticket, recipient) {})
            return recipient
        }

        /** 確定新登記的移除，取出它保留的收件者。 */
        fun commitReplacementRemoval(): Set<MinecraftObserverConnection> {
            val ticket = delivery.capture(tableId) ?: error("table ticket missing")
            assertTrue(delivery.beginRemoval(ticket))
            environment.removeTable(tableId)
            assertTrue(delivery.commitRemoval(ticket))
            return delivery.takeRecordedRecipients(ticket)
        }
    }

    /**
     * 測試用桌子識別碼與一張位置索引條目。
     *
     * @param scope 控制交付排程的測試作用域。
     */
    private class Fixture(scope: TestScope) {
        /** 測試桌子的識別碼。 */
        val tableId = Uuid.random()

        /** 可控制來源生命週期的測試環境。 */
        val environment = FakeTableStateDeliveryEnvironment(TableLocationRegistry())

        /** 玩家目前的連線。 */
        val connections = ObserverConnectionRegistry()

        /** 使用測試主執行緒調度器的桌況交付器。 */
        val delivery = TableStateDelivery(TestDispatchers(scope), environment, connections)

        init {
            environment.addTable(tableId)
        }

        /** 取得目前桌子的來源票據。 */
        fun capture(): TableStateTicket = delivery.capture(tableId) ?: error("table ticket missing")

        /**
         * 為玩家建立新連線，取代先前的連線。
         *
         * @param playerId 玩家。
         * @return 新連線。
         */
        fun connect(playerId: Uuid): MinecraftObserverConnection = connectObserver(connections, playerId)
    }

    /**
     * 沒有任何追蹤或操作中觀察者的受眾；連線查詢交給 [connections]。
     *
     * @property connections 玩家目前的連線。
     */
    private class EmptyObserverAudienceSource(private val connections: ObserverConnectionRegistry) : ObserverAudienceSource {
        override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

        override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = false

        override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

        override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = false

        override fun currentConnection(observerId: Uuid): ObserverConnection? = connections.current(observerId)
    }

    /**
     * 記錄同步器交給平台的失效通知，並照正式送出端經 [delivery] 的移除序列交付：通過最後確認後才取出收件記錄。
     *
     * @property delivery 桌況交付器。
     */
    private class RecordingObserverViewSender(private val delivery: TableStateDelivery) : ObserverViewSender {
        /** 已交付的場地與連線。 */
        val invalidated = mutableListOf<Pair<Uuid, ObserverConnection>>()

        /** 下一次交付移除通知時丟出例外。 */
        var failNextInvalidation = false

        /** 依排入順序記錄的封包種類與收件連線，包含測試自行排入的記錄式送出內容。 */
        val queued = mutableListOf<Pair<String, ObserverConnection>>()

        override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean = true

        override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, update: ObserverViewUpdate, source: Any?): Boolean = true

        override fun captureSource(venueId: Uuid): ObserverVenueSource? = delivery.capture(venueId)

        override fun sendDecision(
            connection: ObserverConnection,
            venueId: Uuid,
            epoch: Long,
            decision: ObserverDecisionDelivery,
            source: ObserverVenueSource,
        ): Boolean = true

        override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
            if (failNextInvalidation) {
                failNextInvalidation = false
                throw IllegalStateException("invalidation")
            }
            val ticket = delivery.removalTicket(venueId, requestId) ?: return false
            return delivery.sendRemoval(ticket) {
                (connections + delivery.takeRecordedRecipients(ticket)).forEach { connection ->
                    invalidated += venueId to connection
                    queued += "removed" to connection
                }
            }
        }
    }

    /** 開始清理 [ticket]、刪除位置並確定移除，與清理成功時的順序相同。 */
    private fun Fixture.commit(ticket: TableStateTicket) {
        assertTrue(delivery.beginRemoval(ticket))
        environment.removeTable(tableId)
        assertTrue(delivery.commitRemoval(ticket))
    }

    /** 在測試主執行緒上執行一次桌況準備與送出。 */
    private suspend fun <T : Any> TestScope.prepareAndSend(
        fixture: Fixture,
        ticket: TableStateTicket,
        prepare: suspend () -> T?,
        send: (T) -> Unit,
    ): Boolean = supervisorScope {
        val deferred = async { fixture.delivery.prepareAndSend(ticket, prepare, send) }
        advanceUntilIdle()
        deferred.await()
    }

    /** 在測試主執行緒上執行一次桌子移除通知。 */
    private suspend fun TestScope.sendRemoval(
        fixture: Fixture,
        ticket: TableStateTicket,
        send: () -> Unit,
    ): Boolean = supervisorScope {
        val deferred = async { fixture.delivery.sendRemoval(ticket, send) }
        advanceUntilIdle()
        deferred.await()
    }

    /**
     * 使用 runTest 控制主執行緒與背景排程的測試調度器。
     *
     * @param scope 提供共用排程器的測試作用域。
     */
    private class TestDispatchers(scope: TestScope) : CoroutineDispatchers {
        override val default: CoroutineDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        override val io: CoroutineDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        override val main: CoroutineDispatcher = StandardTestDispatcher(scope.testScheduler)
        override val aiDecision: CoroutineDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        override val aiDecisionParallelism: Int = 1
    }
}

/**
 * 為玩家建立新連線並登記成目前連線。
 *
 * @param connections 連線登記處。
 * @param playerId 玩家。
 * @return 新連線。
 */
private fun connectObserver(connections: ObserverConnectionRegistry, playerId: Uuid): MinecraftObserverConnection {
    val connection = MinecraftObserverConnection(WorldRuntimeTestSupport.listener(WorldRuntimeTestSupport.player(playerId)), playerId)
    connections.connect(connection)
    return connection
}
