package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

/** 驗證 [replaceFileAtomically] 的重試與放棄條件。 */
class FileReplacementTest {
    /** 只由 [pauses] 推進的時鐘。 */
    private val clock = TestTimeSource()

    /** 記錄每次等待，不實際等待。 */
    private val pauses = mutableListOf<Duration>()

    /** 已嘗試替換的次數。 */
    private var attempts = 0

    /** 沒有遭拒時只替換一次，不等待。 */
    @Test
    fun `an unobstructed file is replaced at once`() {
        replace { }

        assertEquals(1, attempts)
        assertTrue(pauses.isEmpty())
    }

    /** 檔案暫時被占用時，恢復後就完成替換。 */
    @Test
    fun `a file that is briefly in use is replaced once it is free`() {
        replace { attempt ->
            when (attempt) {
                1 -> throw AccessDeniedException("client.toml")
                2 -> throw FileSystemException("client.toml", null, "in use")
            }
        }

        assertEquals(3, attempts)
        assertEquals(listOf(5.milliseconds, 5.milliseconds), pauses)
    }

    /** 一直遭拒時重試到期限為止，並傳出原本的錯誤。 */
    @Test
    fun `a file that stays locked fails at the time limit`() {
        val denied = AccessDeniedException("client.toml")

        val failure = assertFailsWith<AccessDeniedException> { replace { throw denied } }

        assertSame(denied, failure)
        assertEquals(100.milliseconds, pauses.fold(Duration.ZERO, Duration::plus))
        assertEquals(21, attempts)
    }

    /** 替換本身花掉的時間也算在期限內。 */
    @Test
    fun `slow attempts count towards the time limit`() {
        assertFailsWith<AccessDeniedException> {
            replace {
                clock += 60.milliseconds
                throw AccessDeniedException("client.toml")
            }
        }

        assertEquals(2, attempts)
    }

    /** 等待也不會恢復的錯誤直接傳出。 */
    @Test
    fun `other file errors are not retried`() {
        assertFailsWith<NoSuchFileException> { replace { throw NoSuchFileException("client.toml") } }

        assertEquals(1, attempts)
        assertTrue(pauses.isEmpty())
    }

    /**
     * 執行替換並記錄次數與等待。
     *
     * @param onAttempt 收到從 1 開始的嘗試次數，以拋出錯誤代表替換遭拒。
     */
    private fun replace(onAttempt: (Int) -> Unit) = replaceFileAtomically(
        temporary = Path.of("client.toml.tmp"),
        target = Path.of("client.toml"),
        move = { _, _ ->
            attempts += 1
            onAttempt(attempts)
        },
        timeSource = clock,
        pause = { duration ->
            pauses += duration
            clock += duration
        },
    )
}
