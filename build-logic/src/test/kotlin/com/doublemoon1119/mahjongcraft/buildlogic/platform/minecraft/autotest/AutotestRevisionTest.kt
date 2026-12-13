package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

/** 驗證一輪自動測試讀到的版本：提交雜湊與工作樹是否有改動。 */
class AutotestRevisionTest {
    /** 沒有任何改動的工作樹記下目前提交的完整雜湊。 */
    @Test
    fun `a clean worktree records its head commit`() = withRepository { repository ->
        val head = git(repository, "rev-parse", "HEAD").trim()

        assertEquals(AutotestRevision(revision = head, worktree = AutotestRevision.CLEAN), AutotestRevision.read(repository))
    }

    /** 未追蹤、已暫存與未暫存的改動都算改動；被 Git 忽略的檔案不算。 */
    @Test
    fun `untracked, staged and unstaged changes mark the worktree modified but ignored files do not`() = withRepository { repository ->
        repository.resolve("ignored.log").writeText("ignored")
        assertEquals(AutotestRevision.CLEAN, AutotestRevision.read(repository).worktree)

        val untracked = repository.resolve("untracked.txt").apply { writeText("new") }
        assertEquals(AutotestRevision.MODIFIED, AutotestRevision.read(repository).worktree)

        git(repository, "add", untracked.name)
        assertEquals(AutotestRevision.MODIFIED, AutotestRevision.read(repository).worktree)

        git(repository, "commit", "-m", "add")
        repository.resolve(TRACKED).writeText("changed")
        assertEquals(AutotestRevision.MODIFIED, AutotestRevision.read(repository).worktree)
    }

    /** 不是 Git 工作樹的資料夾取不到版本，結果是未知。 */
    @Test
    fun `a folder git cannot read gives an unknown revision`() = withFolder { folder ->
        folder.resolve(".git").writeText("gitdir: missing")

        assertEquals(AutotestRevision(revision = null, worktree = AutotestRevision.UNKNOWN), AutotestRevision.read(folder))
    }

    /** `GIT_DIR`、`GIT_WORK_TREE` 等環境變數指向另一份乾淨的工作樹時，仍讀受測工作樹自己的版本與改動。 */
    @Test
    fun `git variables pointing at another checkout are ignored`() = withRepository { repository ->
        withRepository(content = "other") { other ->
            repository.resolve(TRACKED).writeText("changed")
            val environment = isolatedEnvironment + mapOf(
                "GIT_DIR" to other.resolve(".git").absolutePath,
                "GIT_WORK_TREE" to other.absolutePath,
                "GIT_INDEX_FILE" to other.resolve(".git/index").absolutePath,
            )

            val read = AutotestRevision.read(repository, environment = environment)

            assertEquals(git(repository, "rev-parse", "HEAD").trim(), read.revision)
            assertEquals(AutotestRevision.MODIFIED, read.worktree)
        }
    }

    /** 指定的資料夾不是 Git 找到的工作樹根目錄時，結果是未知。 */
    @Test
    fun `a folder inside the worktree gives an unknown revision`() = withRepository { repository ->
        val inner = repository.resolve("inner").apply { mkdirs() }

        assertEquals(AutotestRevision(revision = null, worktree = AutotestRevision.UNKNOWN), AutotestRevision.read(inner))
    }

    /** 指令超過等待上限仍未結束時強制結束並視為失敗，不等它寫完輸出。 */
    @Test
    fun `a command that does not finish in time gives no output`() = withFolder { folder ->
        val program = folder.resolve("Sleep.java").apply {
            writeText("class Sleep { public static void main(String[] a) throws Exception { System.out.println(\"started\"); Thread.sleep(600_000); } }")
        }
        val java = ProcessHandle.current().info().command().get()

        val output = AutotestRevision.run(
            command = listOf(java, program.absolutePath),
            directory = folder,
            environment = System.getenv(),
            timeout = 200.milliseconds,
        )

        assertNull(output)
    }

    /**
     * 在一個有一個提交的暫存 Git 工作樹中執行。工作樹忽略 `*.log`，結束後刪除。
     *
     * @param content 已提交檔案的內容，不同內容的工作樹有不同的提交。
     * @param body 測試內容。
     */
    private fun withRepository(content: String = "tracked", body: (File) -> Unit) = withFolder { repository ->
        git(repository, "init", "--quiet")
        repository.resolve(".gitignore").writeText("*.log\n")
        repository.resolve(TRACKED).writeText(content)
        git(repository, "add", ".gitignore", TRACKED)
        git(repository, "commit", "--quiet", "-m", "initial")
        body(repository)
    }

    /**
     * 在暫存資料夾中執行，結束後刪除。
     *
     * @param body 測試內容。
     */
    private fun withFolder(body: (File) -> Unit) {
        val folder = createTempDirectory("autotest-revision").toFile()
        try {
            body(folder)
        } finally {
            folder.deleteRecursively()
        }
    }

    /**
     * 在測試用的工作樹執行 Git 指令，不沿用 `GIT_` 開頭的環境變數、不簽署、不讀使用者的提交身分。
     *
     * @param repository 工作樹。
     * @param arguments 指令參數。
     * @return 標準輸出。
     * @throws IllegalStateException 指令失敗時拋出。
     */
    private fun git(repository: File, vararg arguments: String): String {
        val command = listOf("git", "-c", "user.name=autotest", "-c", "user.email=autotest@example.invalid", "-c", "commit.gpgsign=false") +
            arguments
        val process = ProcessBuilder(command).directory(repository).redirectErrorStream(true)
            .apply {
                environment().clear()
                environment().putAll(isolatedEnvironment)
            }
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { "git ${arguments.joinToString(" ")} failed: $output" }
        return output
    }

    private companion object {
        /** 已提交的檔案。 */
        const val TRACKED = "tracked.txt"

        /** 測試程序的環境變數，去掉 `GIT_` 開頭的變數，測試用的 Git 指令只依工作資料夾找工作樹。 */
        val isolatedEnvironment: Map<String, String> = System.getenv().filterKeys { !it.startsWith("GIT_", ignoreCase = true) }
    }
}
