package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeRuntimeEndedException
import com.doublemoon1119.mahjongcraft.format.persistence.core.UnregisteredPersistenceTypeException
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.savedDataPath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [attachAuthoritativeStateOrDisable] 在權威狀態無法讀取時停用麻將功能、而不中斷啟動的測試。 */
class AttachAuthoritativeStateOrDisableTest {
    /** 讀取失敗時不往外拋出，回報檔案與原因。 */
    @Test
    fun `read failure disables mahjong and reports the problem`() = runTest {
        val status = MahjongDataStatus()

        val attached = attachAuthoritativeStateOrDisable(
            attach = { throw UnregisteredPersistenceTypeException("example:custom_rule") },
            report = status::report,
        )

        assertFalse(attached)
        assertFalse(status.isMahjongAvailable)
        assertEquals(
            expected = listOf(
                element = MahjongDataProblem(
                    source = MahjongDataSource.AUTHORITATIVE_STATE,
                    file = savedDataPath(MahjongAuthoritativeSavedData.STORAGE_KEY),
                    cause = MahjongDataLoadCause.MissingExtension("example:custom_rule"),
                ),
            ),
            actual = status.problems,
        )
    }

    /** 成功接上時維持麻將功能，不回報任何問題。 */
    @Test
    fun `successful attach keeps mahjong available`() = runTest {
        val status = MahjongDataStatus()

        val attached = attachAuthoritativeStateOrDisable(attach = {}, report = status::report)

        assertTrue(attached)
        assertTrue(status.isMahjongAvailable)
    }

    /** 接上途中執行階段已結束不是資料問題：停用但不回報。 */
    @Test
    fun `an ended runtime disables mahjong without reporting a data problem`() = runTest {
        val status = MahjongDataStatus()

        val attached = attachAuthoritativeStateOrDisable(attach = { throw AuthoritativeRuntimeEndedException() }, report = status::report)

        assertFalse(attached)
        assertTrue(status.problems.isEmpty())
    }

    /** 協程取消不視為資料無法讀取，照常往外傳且不停用麻將功能。 */
    @Test
    fun `cancellation is rethrown without disabling mahjong`() = runTest {
        val status = MahjongDataStatus()

        assertFailsWith<CancellationException> {
            attachAuthoritativeStateOrDisable(
                attach = { throw CancellationException("test cancellation") },
                report = status::report,
            )
        }

        assertTrue(status.problems.isEmpty())
    }
}
