package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path

/** 記錄暫存檔清理失敗。 */
private val logger = mahjongCraftLogger(ServerConfigManager::class)

/**
 * 建立 [target]，不覆寫既有檔案，也不留下寫到一半的檔案。
 *
 * - 先在同資料夾寫完唯一名稱的暫存檔，再以硬連結發布到目標；目標已存在時（包含同時有另一方先建立）不覆寫，回傳 false。
 * - 建立硬連結失敗而目標仍不存在時，不建立檔案，依失敗的種類回報：
 *   - 檔案系統提供者以 [UnsupportedOperationException] 表明不支援硬連結：回報不支援，請管理員手動建立；
 *   - 作業系統回報沒有更具體型別的錯誤（[FileSystemException] 本身）：回報無法安全建立並附上原因，請管理員手動建立，
 *     不推斷是哪一種原因；
 *   - 其他有具體型別的 I/O 錯誤（例如 [AccessDeniedException]）：照原樣往外傳。
 *   - 前兩種的原本例外保留在 cause。
 * - 結束時嘗試刪除自己的暫存檔；刪除失敗時記錄暫存檔的路徑。
 *
 * @param target 要建立的檔案；所在資料夾必須已存在。
 * @param displayPath 失敗訊息中顯示的路徑。
 * @param write 把完整內容寫進傳入的暫存檔。
 * @param link 以硬連結把暫存檔（第二個參數）發布到目標（第一個參數）。
 * @return 已建立檔案時為 true；目標已存在時為 false。
 * @throws IllegalStateException 檔案系統不支援硬連結，或無法以硬連結安全建立。
 * @throws IOException 寫入暫存檔或發布失敗。
 */
internal fun createFileWithoutOverwrite(
    target: Path,
    displayPath: String,
    write: (Path) -> Unit,
    link: (Path, Path) -> Unit = { linkPath, existing -> Files.createLink(linkPath, existing) },
): Boolean {
    val temp = Files.createTempFile(target.parent, "${target.fileName}.", ".tmp")
    try {
        write(temp)
        return publishWithoutOverwrite(target, temp, displayPath, link)
    } finally {
        try {
            Files.deleteIfExists(temp)
        } catch (exception: IOException) {
            logger.warn("Unable to delete the temporary file {}: {}", temp, exception.message)
        }
    }
}

/**
 * 以硬連結把寫完的暫存檔發布到目標，不覆寫既有檔案。
 *
 * @param target 目標檔案。
 * @param temp 已寫完並關閉的暫存檔，與目標在同一個資料夾。
 * @param displayPath 失敗訊息中顯示的路徑。
 * @param link 建立硬連結的操作。
 * @return 發布成功時為 true；目標已存在時為 false。
 */
private fun publishWithoutOverwrite(target: Path, temp: Path, displayPath: String, link: (Path, Path) -> Unit): Boolean = try {
    link(target, temp)
    true
} catch (_: FileAlreadyExistsException) {
    false
} catch (exception: UnsupportedOperationException) {
    throw IllegalStateException("The file system of $displayPath does not support hard links, so the file cannot be created safely; create the file manually", exception)
} catch (exception: IOException) {
    // 不是每個檔案系統都用專用的例外回報目標已存在。
    when {
        Files.exists(target) -> false
        exception.javaClass == FileSystemException::class.java ->
            throw IllegalStateException("Unable to create $displayPath safely (${exception.message}); create the file manually", exception)
        else -> throw exception
    }
}
