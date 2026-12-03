package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestPace
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTimeSeriesRow
import java.io.BufferedWriter
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * 寫進存檔資料夾的每秒時間序列 CSV。每列寫入後立即 flush，伺服器中途結束也保留已寫的部分。
 *
 * 寫入與關閉互斥，可從不同執行緒呼叫：關閉會等在途的寫入結束，關閉後的寫入不做事，重複關閉也不做事。
 *
 * @property path 檔案位置。
 * @property scenarioId 對局情境識別碼，寫在每一列。
 * @property pace 推進節奏，寫在每一列。
 * @property historyMode 歷史處理方式，寫在每一列。
 * @property writer 寫入檔案的緩衝 writer，每列寫入後 flush。
 */
class StressTimeSeriesFile private constructor(
    val path: Path,
    private val scenarioId: String,
    private val pace: StressTestPace,
    private val historyMode: StressHistoryMode,
    private val writer: BufferedWriter,
) : AutoCloseable {
    /**
     * 寫入一列並立即 flush。
     *
     * @param row 要寫入的彙總資料。
     */
    fun append(row: StressTimeSeriesRow) = synchronized(writer) {
        if (closed) return@synchronized
        writer.write(stressTimeSeriesCsvLine(scenarioId, pace, historyMode, row))
        writer.newLine()
        writer.flush()
    }

    override fun close() = synchronized(writer) {
        if (closed) return@synchronized
        closed = true
        writer.close()
    }

    /** 是否已經關閉。只在持有 [writer] 的鎖時讀寫。 */
    private var closed = false

    companion object {
        /** 撞名時最多嘗試的檔名數。 */
        private const val MAX_NAME_ATTEMPTS = 100

        /**
         * 建立新檔並寫入標題列。
         *
         * @param path 檔案位置。上層資料夾不存在時一併建立。
         * @param scenarioId 對局情境識別碼。
         * @param pace 推進節奏。
         * @param historyMode 歷史處理方式。
         * @return 已建立並寫入標題列的 CSV 檔案。
         */
        fun create(
            path: Path,
            scenarioId: String,
            pace: StressTestPace,
            historyMode: StressHistoryMode,
        ): StressTimeSeriesFile {
            Files.createDirectories(path.parent)
            val (created, writer) = createNew(path)
            writer.write(STRESS_TIME_SERIES_HEADER)
            writer.newLine()
            writer.flush()
            return StressTimeSeriesFile(created, scenarioId, pace, historyMode, writer)
        }

        /**
         * 只建立新檔、不覆寫既有檔案；檔名已存在時依序加上 `-2`、`-3` 尾碼。
         *
         * @param path 想要的路徑。
         * @return 實際建立的路徑與它的寫入器。
         * @throws IOException 建立失敗，或尾碼用完。
         */
        private fun createNew(path: Path): Pair<Path, BufferedWriter> {
            val name = path.fileName.toString()
            val base = name.substringBeforeLast('.')
            val extension = name.substringAfterLast('.', missingDelimiterValue = "")
            for (attempt in 1..MAX_NAME_ATTEMPTS) {
                val candidate = if (attempt == 1) path else path.resolveSibling("$base-$attempt${if (extension.isEmpty()) "" else ".$extension"}")
                try {
                    return candidate to Files.newBufferedWriter(candidate, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
                } catch (_: FileAlreadyExistsException) {
                    continue
                }
            }
            throw FileAlreadyExistsException(path.toString(), null, "No free name after $MAX_NAME_ATTEMPTS attempts")
        }
    }
}
