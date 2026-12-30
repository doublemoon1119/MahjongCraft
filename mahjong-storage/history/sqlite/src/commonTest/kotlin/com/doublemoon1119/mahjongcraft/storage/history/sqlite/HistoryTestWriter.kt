package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.testing.flow.time.ManualTimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 建立與正式環境相同的背景 writer。
 *
 * @param state 權威歷史來源。
 * @return 尚未接上資料庫的 writer。
 */
internal fun historyWriter(state: AuthoritativeStateStore): HistoryOutboxWriter = HistoryOutboxWriter(
    store = state,
    registries = bundledPersistenceRegistries(),
    moduleRegistry = MahjongModuleRegistryImpl(),
    venueDimension = { null },
    presentationNotes = ReplayPresentationNotes.NONE,
    settings = { historySettings() },
    retentionCoordinator = HistoryRetentionCoordinator(historySettings().retention),
    log = SilentStorageLog,
    dispatchers = object : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val io: CoroutineDispatcher = Dispatchers.Default
        override val main: CoroutineDispatcher = Dispatchers.Default
        override val aiDecision: CoroutineDispatcher = Dispatchers.Default
        override val aiDecisionParallelism: Int = 1
    },
    shutdownFlushTimeout = Duration.INFINITE,
    timeSource = ManualTimeSource(),
)

/**
 * 等背景 writer 把待寫事件都寫完或處理掉。
 *
 * @param writer 已接上資料庫的 writer。
 * @param state 這個 writer 的權威歷史來源。
 */
internal suspend fun awaitPendingWritten(writer: HistoryOutboxWriter, state: AuthoritativeStateStore) {
    while (state.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) {
        assertNull(writer.lastError)
        delay(10.milliseconds)
    }
}
