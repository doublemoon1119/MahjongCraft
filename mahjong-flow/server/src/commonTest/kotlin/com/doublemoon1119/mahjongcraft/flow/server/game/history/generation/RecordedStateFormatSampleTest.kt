package com.doublemoon1119.mahjongcraft.flow.server.game.history.generation

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSampleText
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 開著牌譜記錄的伺服器存檔與已提交的標準範例一致：房間、進行中的對局，以及尚未交給牌譜資料庫的事件與記錄進度。
 *
 * - 範例取自固定種子的無頭對局開局後推進幾步的狀態，時鐘固定，事件沒有交出，所以全部留在待寫入佇列。
 * - 寫出的內容只有隨機 ID 每次不同，因此依出現順序換成固定值後比對。
 * - 範例讀回後再寫出，內容必須與範例相同。
 */
class RecordedStateFormatSampleTest {
    /** 開著牌譜記錄的伺服器存檔與範例一致，範例也能完整讀回。 */
    @Test
    fun `a saved state with pending history matches its sample`() = runTest {
        val registries = bundledHeadlessFlowRegistries()
        val store = AuthoritativeStateStore(
            historyRecordingEnabled = true,
            historyClock = FixedClock,
            tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
            enforcesVenueWriteProofs = true,
        )
        val runtime = HeadlessFlowHistoryRuntime.create(
            scenario = TestHeadlessHistoryScenarios.RIICHI_EAST,
            registries = registries,
            store = store,
            decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            matchSeed = testMatchSeed(SEED),
        )
        repeat(STEPS) { check(runtime.step()) { "The sample match stopped before step ${it + 1}" } }
        val snapshot = store.snapshot()
        assertTrue(snapshot.historyRecordingState.pendingEvents.isNotEmpty(), "The sample must hold pending history events")

        val codec = AuthoritativeStatePersistenceCodec(
            registries = bundledPersistenceRegistries(),
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )
        val encoded = codec.encode(rooms = snapshot.rooms.values, games = snapshot.games.values, historyRecordingState = snapshot.historyRecordingState)
        FormatContractFiles.assertText(PATH, FormatSampleText.indentJson(FormatSampleText.fixUuids(encoded)))

        val committed = FormatContractFiles.read(PATH).decodeToString()
        val decoded = codec.decode(committed)
        val rewritten = codec.encode(rooms = decoded.rooms.values, games = decoded.games.values, historyRecordingState = decoded.historyRecordingState)
        assertEquals(FormatSampleText.jsonContent(committed), FormatSampleText.jsonContent(rewritten), "Sample $PATH changed after a read and write")
    }

    /** 每次都回傳同一個時間的時鐘，讓事件時間每次相同。 */
    private object FixedClock : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(EPOCH_MILLIS)
    }

    private companion object {
        /** 範例檔的位置。 */
        const val PATH: String = "samples/authoritative-state-with-history.json"

        /** 範例對局的種子。 */
        const val SEED: Int = 3

        /** 開局後推進的步數：足以出現摸打、鳴牌詢問與多筆事件，檔案仍容易閱讀。 */
        const val STEPS: Int = 4

        /** 固定時鐘的時間。 */
        const val EPOCH_MILLIS: Long = 1_700_000_000_000L
    }
}
