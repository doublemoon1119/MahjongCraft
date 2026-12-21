package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * 比對已提交的格式檔：結構檔與標準範例。
 *
 * - 一般測試比對內容，不一致時失敗並說明如何更新。
 * - 由 `updateFormatContracts` 執行時改為寫入新內容。
 * - 檔案位置相對於格式檔資料夾。資料夾由建置設定以環境變數傳入，沒有時使用測試工作目錄下的 `format`。
 */
object FormatContractFiles {
    /** 是否改寫檔案的環境變數。值為 `true` 時改寫。 */
    const val UPDATE_VARIABLE: String = "MAHJONGCRAFT_FORMAT_CONTRACTS_UPDATE"

    /** 格式檔資料夾的環境變數。 */
    const val DIRECTORY_VARIABLE: String = "MAHJONGCRAFT_FORMAT_CONTRACTS_DIRECTORY"

    /** 這次測試是否改寫檔案。 */
    val updating: Boolean get() = environmentVariable(UPDATE_VARIABLE).toBoolean()

    /**
     * 比對文字檔，以 UTF-8 儲存。
     *
     * @param relativePath 相對於格式檔資料夾的路徑，以 `/` 分隔。
     * @param actual 目前程式寫出的內容。
     * @throws AssertionError 內容不一致或檔案不存在，且不是更新模式時拋出。
     */
    fun assertText(relativePath: String, actual: String) {
        assertBytes(relativePath, actual.encodeToByteArray())
    }

    /**
     * 比對位元組檔。
     *
     * @param relativePath 相對於格式檔資料夾的路徑，以 `/` 分隔。
     * @param actual 目前程式寫出的內容。
     * @throws AssertionError 內容不一致或檔案不存在，且不是更新模式時拋出。
     */
    fun assertBytes(relativePath: String, actual: ByteArray) {
        val file = resolve(relativePath)
        val committed = readOrNull(file)
        if (updating) {
            if (committed == null || !committed.contentEquals(actual)) write(file, actual)
            return
        }
        if (committed == null) throw AssertionError("Format contract file $file is missing. $UPDATE_HINT")
        if (!committed.contentEquals(actual)) throw AssertionError("Format contract file $file does not match the current format. $UPDATE_HINT")
    }

    /**
     * 比對一個以文字描述內容的位元組檔，例如資料庫檔：位元組每次產生都不同（例如含隨機 ID 或壓縮結果），描述文字則每次相同。
     *
     * - 一般測試比對描述文字，並要求位元組檔存在。位元組檔的內容由呼叫端另外讀回檢查。
     * - 更新模式下，描述改變或位元組檔不存在時兩個檔一起改寫。描述沒變時保留原本的位元組檔，更新不會產生無意義的改動。
     *
     * @param bytesPath 位元組檔相對於格式檔資料夾的路徑，以 `/` 分隔。
     * @param actualBytes 目前程式寫出的位元組。
     * @param descriptionPath 描述文字檔相對於格式檔資料夾的路徑，以 `/` 分隔。
     * @param actualDescription 目前寫出內容的描述。
     * @throws AssertionError 描述不一致或任一檔案不存在，且不是更新模式時拋出。
     */
    fun assertDescribedBytes(bytesPath: String, actualBytes: ByteArray, descriptionPath: String, actualDescription: String) {
        val bytesFile = resolve(bytesPath)
        val descriptionFile = resolve(descriptionPath)
        val description = actualDescription.encodeToByteArray()
        if (updating) {
            if (readOrNull(bytesFile) == null || readOrNull(descriptionFile)?.contentEquals(description) != true) {
                write(bytesFile, actualBytes)
                write(descriptionFile, description)
            }
            return
        }
        assertBytes(descriptionPath, description)
        if (readOrNull(bytesFile) == null) throw AssertionError("Format contract file $bytesFile is missing. $UPDATE_HINT")
    }

    /**
     * 讀取已提交的檔案，給讀回測試使用。
     *
     * @param relativePath 相對於格式檔資料夾的路徑，以 `/` 分隔。
     * @return 檔案內容。
     * @throws AssertionError 檔案不存在時拋出。
     */
    fun read(relativePath: String): ByteArray {
        val file = resolve(relativePath)
        return readOrNull(file) ?: throw AssertionError("Format contract file $file is missing. $UPDATE_HINT")
    }

    /**
     * 讀取檔案。
     *
     * @param file 檔案位置。
     * @return 檔案內容；檔案不存在時為 null。
     */
    private fun readOrNull(file: Path): ByteArray? {
        if (!SystemFileSystem.exists(file)) return null
        return SystemFileSystem.source(file).buffered().use { source -> source.readByteArray() }
    }

    /**
     * 寫入檔案，需要時建立資料夾。
     *
     * @param file 檔案位置。
     * @param content 檔案內容。
     */
    private fun write(file: Path, content: ByteArray) {
        file.parent?.let(SystemFileSystem::createDirectories)
        SystemFileSystem.sink(file).buffered().use { sink -> sink.write(content) }
    }

    /**
     * 解析檔案位置。資料夾已存在時換成絕對路徑，讓失敗訊息指出實際位置。
     *
     * @param relativePath 相對於格式檔資料夾的路徑，以 `/` 分隔。
     * @return 檔案位置。
     */
    private fun resolve(relativePath: String): Path {
        val base = Path(environmentVariable(DIRECTORY_VARIABLE) ?: DEFAULT_DIRECTORY)
        val directory = if (SystemFileSystem.exists(base)) SystemFileSystem.resolve(base) else base
        return Path(directory, *relativePath.split('/').toTypedArray())
    }

    /** 沒有傳入資料夾時使用的資料夾名稱，相對於測試工作目錄。 */
    private const val DEFAULT_DIRECTORY: String = "format"

    /** 不一致時的處理說明。 */
    private const val UPDATE_HINT: String =
        "If the change is intended, run the module's updateFormatContracts task and commit the files. " +
            "From 0.4.0 on, an incompatible change to a released stored format also needs a version step, a migration " +
            "and frozen samples of the old version (docs/contributing/persistence.md)."
}
