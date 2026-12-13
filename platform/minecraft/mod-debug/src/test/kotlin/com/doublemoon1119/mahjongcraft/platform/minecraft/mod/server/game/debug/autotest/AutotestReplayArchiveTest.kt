package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayFingerprint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** 驗證寫出整理後牌譜與登記屬於同一次操作：登記完成之前失敗或被取消時，只刪除這次寫的檔案。 */
class AutotestReplayArchiveTest {
    /** 測試用的報告資料夾。 */
    private val folder: Path = createTempDirectory("autotest-replay-archive")

    /** 刪除測試用的報告資料夾。 */
    @AfterTest
    @OptIn(ExperimentalPathApi::class)
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    /** 登記成功時檔案留在正式檔名，指紋與檔案內容相同，資料夾中沒有暫存檔。 */
    @Test
    fun `a registered replay keeps its file`() = runTest {
        val encoded = AutotestReplayTestDocuments.encode()
        var registered: AutotestReplayFingerprint? = null

        val result = AutotestReplayArchive.publish(folder = folder, rule = RULE, ordinal = 0, document = encoded.document, matchId = encoded.matchId) {
            registered = it
            it.sha256
        }

        val path = folder.resolve(AutotestReplayArchive.fileName(RULE, 0))
        assertEquals(registered?.sha256, result)
        assertEquals(AutotestReplayArchive.fileName(RULE, 0), registered?.file)
        assertEquals(AutotestReplayArchive.fingerprint(encoded.document, encoded.matchId), result)
        assertEquals(sha256(path), result)
        assertEquals(listOf(path), path.parent.listDirectoryEntries())
    }

    /** 寫完之後在登記完成之前被取消時，正式檔與暫存檔都不存在。 */
    @Test
    fun `cancellation before registration removes the written file`() = runTest {
        val encoded = AutotestReplayTestDocuments.encode()

        assertFailsWith<CancellationException> {
            AutotestReplayArchive.publish(folder = folder, rule = RULE, ordinal = 0, document = encoded.document, matchId = encoded.matchId) {
                throw CancellationException("cancelled before registration")
            }
        }

        assertEquals(emptyList(), folder.resolve(AutotestReplayArchive.FOLDER).listDirectoryEntries())
    }

    /**
     * 檔案寫完、正式檔建立之後，回到呼叫端之前呼叫端被取消時，取消照常傳出，正式檔與暫存檔都不存在，也沒有登記。
     *
     * 測試用的分派器把檔案工作排到之後執行，呼叫端先暫停；檔案工作執行完才取消呼叫端，所以取消一定發生在正式檔建立之後、
     * 登記之前。
     */
    @Test
    fun `cancellation on the way back from the file work removes both files`() = runTest {
        val encoded = AutotestReplayTestDocuments.encode()
        lateinit var publication: Deferred<Unit>
        var registered = false
        var installed = false
        val files = StandardTestDispatcher(testScheduler)
        val io = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                files.dispatch(
                    context = context,
                    block = {
                        block.run()
                        installed = Files.exists(folder.resolve(AutotestReplayArchive.fileName(RULE, 0)))
                        publication.cancel()
                    },
                )
            }
        }

        publication = async {
            AutotestReplayArchive.publish(folder = folder, rule = RULE, ordinal = 0, document = encoded.document, matchId = encoded.matchId, io = io) { registered = true }
        }

        assertFailsWith<CancellationException> { publication.await() }
        assertTrue(installed)
        assertFalse(registered)
        assertEquals(emptyList(), folder.resolve(AutotestReplayArchive.FOLDER).listDirectoryEntries())
    }

    /** 正式檔名已存在時以失敗結束，原有的檔案不被覆蓋也不被刪除，也沒有留下暫存檔。 */
    @Test
    fun `an existing file is neither replaced nor deleted`() = runTest {
        val encoded = AutotestReplayTestDocuments.encode()
        val path = folder.resolve(AutotestReplayArchive.fileName(RULE, 0))
        Files.createDirectories(path.parent)
        path.writeText("earlier")
        var registered = false

        assertFailsWith<FileAlreadyExistsException> {
            AutotestReplayArchive.publish(folder = folder, rule = RULE, ordinal = 0, document = encoded.document, matchId = encoded.matchId) { registered = true }
        }

        assertFalse(registered)
        assertEquals("earlier", path.readText())
        assertEquals(listOf(path), path.parent.listDirectoryEntries())
    }

    /** 同一個目的地發佈兩次時只有第一次成功，檔案內容與指紋屬於第一次，第二次沒有登記也沒有留下暫存檔。 */
    @Test
    fun `a second publication to the same file fails`() = runTest {
        val first = AutotestReplayTestDocuments.encode()
        val second = AutotestReplayTestDocuments.encode(nextPlayer = 2)
        assertNotEquals(AutotestReplayArchive.fingerprint(first.document, first.matchId), AutotestReplayArchive.fingerprint(second.document, second.matchId))
        val sha = AutotestReplayArchive.publish(folder = folder, rule = RULE, ordinal = 0, document = first.document, matchId = first.matchId) { it.sha256 }
        val path = folder.resolve(AutotestReplayArchive.fileName(RULE, 0))
        val content = path.readText()
        var registered = false

        assertFailsWith<FileAlreadyExistsException> {
            AutotestReplayArchive.publish(folder = folder, rule = RULE, ordinal = 0, document = second.document, matchId = second.matchId) { registered = true }
        }

        assertFalse(registered)
        assertEquals(content, path.readText())
        assertEquals(sha, sha256(path))
        assertEquals(listOf(path), path.parent.listDirectoryEntries())
    }

    /** 規則識別碼中的 `:` 與 `/` 換成 `-`，放在牌譜子資料夾中。 */
    @Test
    fun `file names replace separators in rule ids`() {
        assertEquals("replays/mahjongcraft-riichi-four-2.json", AutotestReplayArchive.fileName("mahjongcraft:riichi/four", 2))
    }

    /**
     * 直接以檔案的位元組計算 SHA-256。
     *
     * @param path 檔案。
     * @return 十六進位小寫的雜湊。
     */
    private fun sha256(path: Path): String = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).toHexString()

    private companion object {
        /** 測試用的規則識別碼。 */
        const val RULE = "mahjongcraft:riichi"
    }
}
