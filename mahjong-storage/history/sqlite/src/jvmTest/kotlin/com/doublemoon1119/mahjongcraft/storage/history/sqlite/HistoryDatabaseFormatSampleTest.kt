package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSampleText
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 牌譜資料庫與重播資料的標準範例。
 *
 * - 資料庫範例以正式流程寫入：一場完整封存的台灣麻將對局（補花有交易中間畫面），另一場日麻對局轉移到一半就中止，
 *   留下待封存事件與中止記錄。
 *   資料庫檔含隨機 ID，因此另附一份換掉 ID 的內容描述，比對描述；資料庫檔本身由目前的讀取程式讀回檢查。
 * - 重播範例是資料庫保存的 gzip 格式，有與沒有交易中間畫面各一份。重播把字串收進依字母排序的字典，事後替換 ID 會打亂
 *   順序，因此先把封存對局的事件經由事件存檔格式換成固定 ID，再以重播寫入程式編碼。
 * - 範例對局以固定種子與固定時鐘產生，內容每次相同。
 */
class HistoryDatabaseFormatSampleTest {
    /** 事件與牌譜之間的轉換器。 */
    private val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())

    /** 寫出的資料庫與重播資料與範例一致，已提交的範例也能由目前的讀取程式完整讀回。 */
    @Test
    fun `a seeded history database and its replays match their samples`() = runBlocking<Unit> {
        val generated = generate()
        assertEquals(
            expected = decode(encodeReplay(generated.archivedEvents, includeStepFrames = true)),
            actual = decode(readReplayText(generated.database, generated.archivedMatchId)),
            message = "The archived replay must be the replay writer's output with step frames",
        )
        val fixedEvents = withFixedIds(generated.archivedEvents)
        val withFrames = encodeReplay(fixedEvents, includeStepFrames = true)
        val withoutFrames = encodeReplay(fixedEvents, includeStepFrames = false)
        assertTrue(frameCount(withFrames) > 0, "The archived sample match must record step frames")
        assertEquals(0, frameCount(withoutFrames))

        FormatContractFiles.assertBytes(REPLAY_WITH_FRAMES, HistoryReplayPayloadCodec.compress(withFrames))
        FormatContractFiles.assertBytes(REPLAY_WITHOUT_FRAMES, HistoryReplayPayloadCodec.compress(withoutFrames))
        FormatContractFiles.assertDescribedBytes(
            bytesPath = DATABASE,
            actualBytes = generated.database.readBytes(),
            descriptionPath = DATABASE_DESCRIPTION,
            actualDescription = FormatSampleText.fixUuids(describe(generated.database)),
        )

        assertReplaySampleReadable(REPLAY_WITH_FRAMES, withFrames)
        assertReplaySampleReadable(REPLAY_WITHOUT_FRAMES, withoutFrames)
        assertDatabaseSampleReadable(withFrames)
    }

    /** 已發布版本寫出的牌譜資料庫能開啟：封存的重播能完整解碼，待封存事件都能還原成事件。 */
    @Test
    fun `history databases written by released versions are readable`() = runBlocking<Unit> {
        RELEASED_VERSIONS.forEach { version ->
            val copy = copyOf("samples/$version/history-database.sqlite")
            withDatabase(copy) { store ->
                assertTrue(frameCount(readReplayText(copy, store.readReplayIds().single())) > 0, "The $version replay lost its step frames")
                assertPendingEventsReadable(store)
            }
        }
    }

    /** 已發布版本寫出的重播能完整解碼，有與沒有交易中間畫面的兩份內容形狀相同。 */
    @Test
    fun `replays written by released versions are readable`() = runBlocking<Unit> {
        RELEASED_VERSIONS.forEach { version ->
            val withFrames = readReplaySample("samples/$version/replay-with-frames.json.gz")
            val withoutFrames = readReplaySample("samples/$version/replay-without-frames.json.gz")

            assertTrue(frameCount(withFrames) > 0)
            assertEquals(0, frameCount(withoutFrames))
            assertEquals(shape(withFrames).map { it.size }, shape(withoutFrames).map { it.size })
        }
    }

    /**
     * 以重播寫入程式編碼一場對局。
     *
     * @param events 對局的全部事件，依序號排列。
     * @param includeStepFrames 是否保存交易中間畫面。
     * @return 重播 JSON。
     */
    private fun encodeReplay(events: List<HistoryOutboxEvent>, includeStepFrames: Boolean): String = persistenceJson.encodeToString(
        serializer = JsonObject.serializer(),
        value = CompactReplayCodec.encodeCompact(
            events = events,
            mapper = mapper,
            registries = bundledPersistenceRegistries(),
            presentationNotes = ReplayPresentationNotes.NONE,
            includeStepFrames = includeStepFrames,
        ),
    )

    /**
     * 把事件中的 UUID 依出現順序換成固定值：經由事件存檔格式寫出、替換、再讀回。
     *
     * @param events 對局的全部事件。
     * @return ID 固定的同一批事件。
     */
    private fun withFixedIds(events: List<HistoryOutboxEvent>): List<HistoryOutboxEvent> {
        // 寫出的 JSON 會跳脫字串中的換行，所以每筆事件各佔一行。
        val text = events.joinToString("\n") { persistenceJson.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), mapper.encodePendingEvent(it)) }
        return FormatSampleText.fixUuids(text).lines().map { line ->
            mapper.decodePendingEvent(persistenceJson.decodeFromString(HistoryOutboxEventPersistenceDto.serializer(), line))
        }
    }

    /**
     * 以正式流程寫出範例資料庫。
     *
     * @return 寫好並關閉的資料庫與封存對局的內容。
     */
    private suspend fun generate(): GeneratedDatabase {
        val fixture = HistoryGenerationFixture(FixedClock)
        val database = createTempDirectory("mahjongcraft-history-sample-").resolve("history.sqlite")
        val liveStore = fixture.liveStore()
        val writer = fixture.writer(liveStore)
        val archivedEvents = mutableListOf<HistoryOutboxEvent>()
        val archived = fixture.runtime(ARCHIVED_SEED, HistoryGenerationFixture.TAIWAN_EAST)
        try {
            writer.attach(database)
            val session = checkNotNull(writer.currentSessionId)
            fixture.generate(archived, writer, liveStore, database, session, onTransferred = { archivedEvents += it })
            fixture.generate(fixture.runtime(INTERRUPTED_SEED), writer, liveStore, database, session, maxBatches = INTERRUPTED_BATCHES)
        } finally {
            writer.detach()
        }
        check(!Path.of("$database-wal").exists()) { "The sample database must be closed with its write-ahead log merged" }
        // 封存時刪除的待封存事件留下大量空頁，壓實後再提交。只重排頁面，資料表、設定與內容都不變。
        DriverManager.getConnection("jdbc:sqlite:${database.toAbsolutePath()}").use { connection ->
            connection.createStatement().use { it.execute("VACUUM") }
        }
        return GeneratedDatabase(database, archived.matchId().toString(), archivedEvents)
    }

    /**
     * 讀出資料庫中一場對局的重播文字。
     *
     * @param database 資料庫檔。
     * @param matchId 對局 ID。
     * @return 重播 JSON。
     */
    private suspend fun readReplayText(database: Path, matchId: String): String = withDatabase(database) { store ->
        val read = store.readReplayPayload(matchId, HISTORY_REPLAY_QUERY_BYTES)
        checkNotNull(read as? HistoryReplayPayloadRead.Found) { "The replay of match $matchId is not readable: $read" }.payload
    }

    /**
     * 已提交的重播範例解壓後與目前寫出的內容相同，並能由重播解碼程式完整讀出。
     *
     * @param path 範例位置。
     * @param expected 目前寫出的重播 JSON。
     */
    private suspend fun assertReplaySampleReadable(path: String, expected: String) {
        assertEquals(decode(expected), decode(readReplaySample(path)), "Sample $path reads differently from the current replay")
    }

    /**
     * 讀出已提交的重播範例。
     *
     * @param path 範例位置。
     * @return 重播 JSON。
     */
    private suspend fun readReplaySample(path: String): String {
        val read = HistoryReplayPayloadCodec.decompress(FormatContractFiles.read(path), HISTORY_REPLAY_QUERY_BYTES)
        return checkNotNull(read as? HistoryReplayPayloadRead.Found) { "Sample $path is not readable: $read" }.payload
    }

    /**
     * 複製已提交的資料庫範例，讓開啟資料庫不會改到範例。
     *
     * @param path 範例位置。
     * @return 複製出的資料庫檔。
     */
    private fun copyOf(path: String): Path = createTempDirectory("mahjongcraft-history-sample-read-").resolve("history.sqlite").apply { writeBytes(FormatContractFiles.read(path)) }

    /**
     * 資料庫中有待封存事件，而且都能還原成事件。
     *
     * @param store 開啟的資料庫。
     */
    private suspend fun assertPendingEventsReadable(store: SqliteHistoryStore) {
        val pending = store.readAllPending()
        assertTrue(pending.isNotEmpty(), "The sample database must hold pending events")
        val pendingEvents = PendingHistoryEvents()
        pending.forEach { record -> pendingEvents.decode(record, mapper) }
    }

    /**
     * 已提交的資料庫範例能由目前的資料庫程式開啟：內容與描述相同，封存的重播與範例有同樣的局數、交易數與中間畫面數，
     * 待封存事件都能還原成事件。
     *
     * @param replay 目前寫出的封存對局重播 JSON。
     */
    private suspend fun assertDatabaseSampleReadable(replay: String) {
        val copy = copyOf(DATABASE)
        val description = FormatContractFiles.read(DATABASE_DESCRIPTION).decodeToString()
        withDatabase(copy) { store ->
            val replayId = store.readReplayIds().single()
            assertEquals(shape(replay), shape(readReplayText(copy, replayId)), "The sample database replay differs")
            assertPendingEventsReadable(store)
        }
        assertEquals(description, FormatSampleText.fixUuids(describe(copy)), "The sample database does not match its description")
    }

    /**
     * 重播的解碼結果。
     *
     * @param replay 重播 JSON。
     * @return 每一局逐交易的內容。
     */
    private fun decode(replay: String) = CompactReplayCodec.decodeCompact(persistenceJson.decodeFromString(JsonObject.serializer(), replay))

    /**
     * 重播的形狀：每一局每筆交易的中間畫面數。不含內容，ID 不同的同一場對局形狀相同。
     *
     * @param replay 重播 JSON。
     * @return 每一局逐交易的中間畫面數。
     */
    private fun shape(replay: String): List<List<Int>> = decode(replay).map { round -> round.map { it.frames.size } }

    /**
     * 重播保存的交易中間畫面數。
     *
     * @param replay 重播 JSON。
     * @return 所有交易的中間畫面總數。
     */
    private fun frameCount(replay: String): Int = decode(replay).sumOf { round -> round.sumOf { it.frames.size } }

    /**
     * 列出資料庫每張表的建立語句與每一列，依寫入順序排列，給審查與比對使用；結構改變時範例資料庫也會重新產生。
     *
     * - gzip 資料只標示為 gzip：壓縮結果與重播字典的參照長度都隨 ID 不同，內容另由重播範例檢查。
     * - 文字中的換行與定位字元轉成跳脫寫法，每列保持一行。
     *
     * @param database 資料庫檔。
     * @return 內容描述。
     */
    private suspend fun describe(database: Path): String = buildString {
        DriverManager.getConnection("jdbc:sqlite:${database.toAbsolutePath()}").use { connection ->
            val tables = connection.createStatement().use { statement ->
                statement.executeQuery("SELECT name, sql FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name").use { rows ->
                    generateSequence { if (rows.next()) rows.getString(1) to rows.getString(2) else null }.toList()
                }
            }
            tables.forEach { (table, schema) ->
                appendLine("## $table")
                appendLine(schema)
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT * FROM $table ORDER BY rowid").use { rows ->
                        val columns = (1..rows.metaData.columnCount).map(rows.metaData::getColumnName)
                        while (rows.next()) {
                            appendLine(columns.mapIndexed { index, column -> "$column=${cell(rows.getObject(index + 1))}" }.joinToString("\t"))
                        }
                    }
                }
                appendLine()
            }
        }
    }

    /**
     * 一個欄位值的描述。
     *
     * @param value 欄位值。
     * @return 描述文字。
     */
    private suspend fun cell(value: Any?): String = when (value) {
        null -> "NULL"
        is ByteArray -> {
            val read = HistoryReplayPayloadCodec.decompress(value, HISTORY_REPLAY_QUERY_BYTES)
            if (read is HistoryReplayPayloadRead.Found) "gzip" else "blob(${value.size} bytes)"
        }
        else -> value.toString().replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
    }

    /**
     * 寫好的範例資料庫。
     *
     * @property database 資料庫檔。
     * @property archivedMatchId 封存對局的 ID。
     * @property archivedEvents 封存對局的全部事件，依序號排列。
     */
    private class GeneratedDatabase(val database: Path, val archivedMatchId: String, val archivedEvents: List<HistoryOutboxEvent>)

    /** 每次都回傳同一個時間的時鐘，讓資料庫中的時間每次相同。 */
    private object FixedClock : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(EPOCH_MILLIS)
    }

    private companion object {
        /** 保留了牌譜範例的已發布版本。 */
        val RELEASED_VERSIONS: List<String> = listOf("v0.4.0", "v0.4.1")

        /** 資料庫範例。 */
        const val DATABASE: String = "samples/history-database.sqlite"

        /** 資料庫範例的內容描述。 */
        const val DATABASE_DESCRIPTION: String = "samples/history-database.txt"

        /** 有交易中間畫面的重播範例。 */
        const val REPLAY_WITH_FRAMES: String = "samples/replay-with-frames.json.gz"

        /** 沒有交易中間畫面的重播範例。 */
        const val REPLAY_WITHOUT_FRAMES: String = "samples/replay-without-frames.json.gz"

        /** 完整封存的對局的種子。 */
        const val ARCHIVED_SEED: Int = 1

        /** 中途中止的對局的種子。 */
        const val INTERRUPTED_SEED: Int = 2

        /** 中止前轉移的批次數。 */
        const val INTERRUPTED_BATCHES: Int = 3

        /** 固定時鐘的時間。 */
        const val EPOCH_MILLIS: Long = 1_700_000_000_000L
    }
}
