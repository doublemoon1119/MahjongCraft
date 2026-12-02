package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 驗證不覆寫地建立檔案：競爭時讀到勝方完整內容、不支援硬連結時請管理員手動建立、其他失敗照原樣回報，暫存檔都清掉。 */
class FileCreationWithoutOverwriteTest {
    /** 測試用的資料夾。 */
    private val directory: Path = createTempDirectory("mahjongcraft-file-creation-test")

    /** 要建立的檔案。 */
    private val target: Path = directory.resolve("server.toml")

    /** 刪除測試資料夾。 */
    @AfterTest
    fun deleteDirectory() {
        directory.toFile().deleteRecursively()
    }

    /** 沒有競爭時建立檔案，內容是寫進暫存檔的完整內容。 */
    @Test
    fun `a missing file is created with the full content`() {
        assertTrue(createFileWithoutOverwrite(target = target, displayPath = DISPLAY, write = { Files.writeString(it, OURS) }))

        assertEquals(OURS, Files.readString(target))
        assertOnlyTarget()
    }

    /** 兩方都確認缺檔之後，另一方先發布：這一方不覆寫，目標是勝方的完整內容，暫存檔清掉。 */
    @Test
    fun `losing the race keeps the winner's content`() {
        val created = createFileWithoutOverwrite(target = target, displayPath = DISPLAY, write = { Files.writeString(it, OURS) }) { link, existing ->
            Files.writeString(target, WINNER)
            Files.createLink(link, existing)
        }

        assertFalse(created)
        assertEquals(WINNER, Files.readString(target))
        assertOnlyTarget()
    }

    /**
     * 建立硬連結失敗時請管理員手動建立，原因保留，不留下目標或暫存檔：
     *
     * - 提供者表明不支援硬連結時，訊息說不支援。
     * - 作業系統回報沒有更具體型別的錯誤時，訊息只說無法安全建立並附上原因，不說不支援。
     */
    @Test
    fun `a failed hard link asks to create the file manually`() {
        val cases = listOf(
            UnsupportedOperationException("no links") to true,
            FileSystemException(target.toString(), null, "Incorrect function") to false,
        )
        cases.forEach { (cause, unsupported) ->
            val failure = assertFailsWith<IllegalStateException> {
                createFileWithoutOverwrite(target = target, displayPath = DISPLAY, write = { Files.writeString(it, OURS) }) { _, _ -> throw cause }
            }

            val message = failure.message.orEmpty()
            assertTrue(message.contains("create the file manually") && message.contains(DISPLAY), "${cause.javaClass.simpleName}: $message")
            assertEquals(unsupported, message.contains("does not support hard links"), message)
            if (!unsupported) assertTrue(message.contains("Incorrect function"), message)
            assertSame(cause, failure.cause)
            assertFalse(Files.exists(target))
            assertEquals(emptyList(), fileNames())
        }
    }

    /** 有專用型別的 I/O 失敗（例如存取被拒）照原樣往外傳，不留下目標或暫存檔。 */
    @Test
    fun `other io failures keep their own cause`() {
        val denied = AccessDeniedException(target.toString())

        val failure = assertFailsWith<AccessDeniedException> {
            createFileWithoutOverwrite(target = target, displayPath = DISPLAY, write = { Files.writeString(it, OURS) }) { _, _ -> throw denied }
        }

        assertSame(denied, failure)
        assertIs<AccessDeniedException>(failure)
        assertFalse(Files.exists(target))
        assertEquals(emptyList(), fileNames())
    }

    /** 確認資料夾裡只有目標檔，沒有留下暫存檔。 */
    private fun assertOnlyTarget() {
        assertEquals(listOf(target.fileName.toString()), fileNames())
    }

    /** @return 資料夾裡的檔名。 */
    private fun fileNames(): List<String> = Files.list(directory).use { files -> files.map { it.fileName.toString() }.toList() }

    /** 測試用的內容與顯示路徑。 */
    private companion object {
        /** 失敗訊息中顯示的路徑。 */
        const val DISPLAY = "<test>/server.toml"

        /** 這一方要寫入的內容。 */
        const val OURS = "[mahjong-tile]\nphysical-collision-enabled = true\n"

        /** 競爭勝方寫入的內容。 */
        const val WINNER = "[mahjong-tile]\nphysical-collision-enabled = false\n"
    }
}
