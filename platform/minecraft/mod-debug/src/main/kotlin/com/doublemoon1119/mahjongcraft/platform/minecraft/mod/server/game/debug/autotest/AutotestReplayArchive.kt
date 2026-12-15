@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayFingerprint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryReplayDocumentRead
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.replayDocument
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 自動測試讀取封存牌譜的共用步驟：確認封存、讀出文件、整理後寫進報告資料夾並登記指紋。伺服器與用戶端的自動測試共用。
 *
 * - 每個函式都只查一次或寫一次，等待由呼叫端在自己的情境中進行。
 * - 同一次確認與讀取使用呼叫端傳入的同一個歷史工作階段；工作階段換掉時以失敗結束。
 */
internal object AutotestReplayArchive {
    /** 報告資料夾中存放整理後牌譜的子資料夾。 */
    const val FOLDER: String = "replays"

    /** 讀取一場牌譜時允許的解壓後大小。測試的單場牌譜在 1 MB 以內。 */
    const val MAXIMUM_BYTES: Int = 8 * 1024 * 1024

    /** 一場整理後牌譜的字元數上限。測試的單場整理後約 1 MB 以內。 */
    const val NORMALIZED_MAXIMUM_CHARS: Long = 32L * 1024 * 1024

    private val logger = mahjongCraftLogger(AutotestReplayArchive::class)

    /**
     * 查一次這一場是否已封存進牌譜。
     *
     * - 先讀權威紀錄狀態，再查收據：收據沒有 Replay 時，依先前讀到的狀態判斷是否還會封存。
     * - 牌譜 session 換掉或結束時算失敗：同一次等待只認開始時的 session。
     * - 已被清理、資料庫或權威紀錄狀態記下遺失的事件、停止記錄或沒有完成的終點、場次已結束（沒有待寫事件與記錄狀態）卻沒有
     *   Replay，或牌譜管理回報其他錯誤時算失敗。
     *
     * @param world 所屬存檔的伺服器端服務。
     * @param matchId 這一場的識別碼。
     * @param sessionId 等待開始時的牌譜 session。
     * @return 這一次查詢的結果。
     */
    suspend fun archiveOutcome(world: WorldEntryServices, matchId: Uuid, sessionId: Uuid): AutotestArchiveOutcome {
        val writer = world.historyWriter
        if (writer.currentSessionId != sessionId) return AutotestArchiveOutcome.Failed("the history session changed")
        val recording = world.authoritativeStore.state.value.historyRecordingState
        val id = matchId.toString()
        return when (val result = writer.generationReceipt(setOf(matchId), sessionId)) {
            is HistoryManagementResult.Busy -> AutotestArchiveOutcome.Pending
            is HistoryManagementResult.Success -> when {
                id in result.value.pruned -> AutotestArchiveOutcome.Failed("the match was pruned")
                id in result.value.replayBytes -> AutotestArchiveOutcome.Archived
                id in result.value.unarchivable -> AutotestArchiveOutcome.Failed("the history database records a gap, a recording stop or an incomplete end")
                matchId in recording.firstMissingSequenceByMatchId ->
                    AutotestArchiveOutcome.Failed("the recording misses sequence ${recording.firstMissingSequenceByMatchId[matchId]}")
                recording.terminalByMatchId[matchId]?.completed == false -> AutotestArchiveOutcome.Failed("the recording did not complete")
                matchId !in recording.terminalByMatchId &&
                    matchId !in recording.nextSequenceByMatchId &&
                    matchId !in recording.decisionsByMatchId &&
                    recording.pendingEvents.none { it.matchId == matchId } -> AutotestArchiveOutcome.Failed("the recording settled without a replay")
                else -> AutotestArchiveOutcome.Pending
            }
            else -> AutotestArchiveOutcome.Failed("history management returned $result")
        }
    }

    /**
     * 讀一次已封存的牌譜文件。另一項歷史管理工作進行中時為等待中。
     *
     * @param world 所屬存檔的伺服器端服務。
     * @param matchId 這一場的識別碼。
     * @param sessionId 確認封存時的牌譜 session。
     * @return 讀到的文件；讀不到、session 換掉或牌譜管理回報錯誤時為失敗並寫明原因。
     */
    suspend fun readDocument(world: WorldEntryServices, matchId: Uuid, sessionId: Uuid): AutotestWaitOutcome<JsonObject> {
        val writer = world.historyWriter
        if (writer.currentSessionId != sessionId) return AutotestWaitOutcome.Failed("The history session changed")
        return when (val result = writer.replayDocument(matchId, MAXIMUM_BYTES, sessionId)) {
            is HistoryManagementResult.Busy -> AutotestWaitOutcome.Pending("History management is busy")
            is HistoryManagementResult.Success -> when (val value = result.value) {
                is HistoryReplayDocumentRead.Found -> AutotestWaitOutcome.Ready(value.document)
                else -> AutotestWaitOutcome.Failed("Read $value after the archive receipt")
            }
            else -> AutotestWaitOutcome.Failed("History management returned $result")
        }
    }

    /**
     * 整理後牌譜在報告資料夾中的相對路徑。規則識別碼中的 `:` 與 `/` 換成 `-`。
     *
     * @param rule 規則識別碼。
     * @param ordinal 這張牌桌的第幾場對局，從 0 起算。
     * @return 相對路徑。
     */
    fun fileName(rule: String, ordinal: Int): String = "$FOLDER/${rule.replace(':', '-').replace('/', '-')}-$ordinal.json"

    /**
     * 算出一份牌譜整理後的指紋，不寫出內容。
     *
     * @param document 牌譜文件。
     * @param matchId 這場牌譜應屬的對局。
     * @return SHA-256 指紋。
     * @throws IllegalArgumentException 牌譜不符合格式時。
     * @throws IllegalStateException 超過字元數上限時。
     */
    fun fingerprint(document: JsonObject, matchId: Uuid): String = AutotestReplayNormalizer.write(document, matchId, DiscardingAppendable, NORMALIZED_MAXIMUM_CHARS).sha256

    /**
     * 整理一份牌譜寫進報告資料夾，再以 [register] 登記。
     *
     * - 先寫到同一資料夾中這次取得的暫存檔，寫完再以硬連結建立正式檔名並刪除暫存檔；正式檔名已存在時以失敗結束，不覆蓋。
     *   檔案系統不支援硬連結時同樣以失敗結束。
     * - 寫出與登記屬於同一次操作：在 [register] 完成之前失敗或被取消時，只刪除這次寫的暫存檔與這次換上的正式檔，
     *   不動其他檔案。刪不掉時只記錄，不取代原本的失敗或取消。
     *
     * @param T 登記的結果。
     * @param folder 報告資料夾。
     * @param rule 規則識別碼。
     * @param ordinal 這張牌桌的第幾場對局，從 0 起算。
     * @param document 牌譜文件。
     * @param matchId 這場牌譜應屬的對局。
     * @param io 執行檔案操作的分派器。
     * @param register 登記寫出的牌譜；檔案建立之後在呼叫端的協程中同步執行，期間不會暫停。
     * @return [register] 的結果。
     * @throws IllegalArgumentException 牌譜不符合格式時。
     * @throws IllegalStateException 超過字元數上限時。
     * @throws java.nio.file.FileAlreadyExistsException 正式檔名已存在時。
     * @throws UnsupportedOperationException 檔案系統不支援硬連結時。
     */
    suspend fun <T> publish(
        folder: Path,
        rule: String,
        ordinal: Int,
        document: JsonObject,
        matchId: Uuid,
        io: CoroutineContext = Dispatchers.IO,
        register: (AutotestReplayFingerprint) -> T,
    ): T {
        val file = fileName(rule, ordinal)
        val path = folder.resolve(file)
        var temporary: Path? = null
        var placed = false
        var registered = false
        try {
            val recorded = withContext(io) {
                Files.createDirectories(path.parent)
                val acquired = Files.createTempFile(path.parent, "${path.fileName}.", ".tmp").also { temporary = it }
                val written = Files.newBufferedWriter(acquired, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { out ->
                    AutotestReplayNormalizer.write(document, matchId, out, NORMALIZED_MAXIMUM_CHARS)
                }
                // 硬連結在目的地已存在時失敗，建立本身是原子的，不會取代既有的檔案。
                Files.createLink(path, acquired)
                placed = true
                Files.delete(acquired)
                temporary = null
                AutotestReplayFingerprint(
                    rule = rule,
                    matchIndex = ordinal,
                    normalization = AutotestReplayNormalizer.VERSION,
                    sha256 = written.sha256,
                    transactionCount = written.transactionCount,
                    file = file,
                )
            }
            return register(recorded).also { registered = true }
        } finally {
            if (!registered) {
                temporary?.let { owned -> runCatching { Files.deleteIfExists(owned) }.onFailure { logger.warn("Could not delete the temporary replay file {}", owned, it) } }
                if (placed) runCatching { Files.deleteIfExists(path) }.onFailure { logger.warn("Could not delete the unregistered replay file {}", path, it) }
            }
        }
    }

    /** 只算指紋、不保留內容的輸出。 */
    private object DiscardingAppendable : Appendable {
        override fun append(csq: CharSequence?): Appendable = this

        override fun append(csq: CharSequence?, start: Int, end: Int): Appendable = this

        override fun append(c: Char): Appendable = this
    }
}
