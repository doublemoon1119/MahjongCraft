package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** [replyingOnFailure]：背景工作失敗時一定回覆，取消時不回覆。 */
class DebugCommandFailureReplyTest {
    /** 成功時回傳結果，不回覆失敗。 */
    @Test
    fun `a successful work returns its result without a failure reply`() = runTest {
        val replies = mutableListOf<String>()

        val result = replyingOnFailure(TestCoroutineDispatchers(), replies::add) { "done" }

        assertEquals("done", result)
        assertEquals(emptyList(), replies)
    }

    /** 失敗時先回覆失敗，再丟出原本的例外。 */
    @Test
    fun `a failed work replies before rethrowing`() = runTest {
        val replies = mutableListOf<String>()
        val failure = IllegalStateException("broken")

        val thrown = assertFailsWith<IllegalStateException> { replyingOnFailure<Unit>(TestCoroutineDispatchers(), replies::add) { throw failure } }

        assertSame(failure, thrown)
        assertEquals(listOf("The debug command failed: broken"), replies)
    }

    /** 取消時不回覆，取消照樣往外傳。 */
    @Test
    fun `a cancelled work does not reply`() = runTest {
        val replies = mutableListOf<String>()

        assertFailsWith<CancellationException> { replyingOnFailure<Unit>(TestCoroutineDispatchers(), replies::add) { throw CancellationException("stopping") } }

        assertEquals(emptyList(), replies)
    }
}
