package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 一輪自動測試所測的程式版本。
 *
 * @property revision 受測工作樹目前提交的完整雜湊。取不到 Git 資訊時為 null。
 * @property worktree 工作樹的狀態：
 *   - [CLEAN]：Git 沒有回報已暫存、未暫存或未追蹤的改動，不含被忽略的檔案。
 *   - [MODIFIED]：Git 回報了已暫存、未暫存或未追蹤的改動。
 *   - [UNKNOWN]：取不到 Git 資訊。
 */
internal data class AutotestRevision(val revision: String?, val worktree: String) {
    companion object {
        /** Git 沒有回報已暫存、未暫存或未追蹤的改動，不含被忽略的檔案。 */
        const val CLEAN: String = "clean"

        /** Git 回報了已暫存、未暫存或未追蹤的改動。 */
        const val MODIFIED: String = "modified"

        /** 取不到 Git 資訊。 */
        const val UNKNOWN: String = "unknown"

        /** 等一個 Git 指令結束的預設上限，超過時視為取不到 Git 資訊。 */
        val GIT_TIMEOUT: Duration = 60.seconds

        /** 取不到 Git 資訊時的結果。 */
        private val unknown = AutotestRevision(revision = null, worktree = UNKNOWN)

        /**
         * 讀受測工作樹的版本。
         *
         * - Git 指令不沿用 `GIT_` 開頭的環境變數，例如 `GIT_DIR`、`GIT_WORK_TREE`、`GIT_INDEX_FILE`，只依 [repository] 找工作樹。
         * - Git 找到的工作樹根目錄必須就是 [repository]。
         * - 提交雜湊取自 `git rev-parse HEAD`，必須是 40 個十六進位字元。
         * - 改動取自 `git status --porcelain --untracked-files=all`，有任何一行就是 [MODIFIED]。被 Git 忽略的檔案不算。
         * - 任何一個指令失敗、逾時或輸出不符時，整個結果都是 [UNKNOWN]。
         *
         * @param repository 受測工作樹的根資料夾。
         * @param environment 執行 Git 的環境變數，`GIT_` 開頭的會先移除。
         * @param timeout 等一個 Git 指令結束的上限。
         * @return 版本。
         */
        fun read(repository: File, environment: Map<String, String> = System.getenv(), timeout: Duration = GIT_TIMEOUT): AutotestRevision {
            val gitEnvironment = environment.filterKeys { !it.startsWith(GIT_VARIABLE_PREFIX, ignoreCase = true) }
            fun git(vararg arguments: String) = run(command = listOf("git", *arguments), directory = repository, environment = gitEnvironment, timeout = timeout)
            val root = git("rev-parse", "--show-toplevel")?.trim()?.takeIf(String::isNotEmpty) ?: return unknown
            if (File(root).canonicalFile != repository.canonicalFile) return unknown
            val head = git("rev-parse", "HEAD")?.trim()?.takeIf(COMMIT::matches) ?: return unknown
            val status = git("status", "--porcelain", "--untracked-files=all") ?: return unknown
            return AutotestRevision(revision = head, worktree = if (status.isBlank()) CLEAN else MODIFIED)
        }

        /**
         * 執行一個指令並取得標準輸出。
         *
         * - 標準輸入立即關閉；標準輸出寫到暫存檔，等待上限從啟動就開始計算，指令卡住時不會因為讀輸出而一直等下去。
         * - 逾時或等待被中斷時強制結束指令。
         *
         * @param command 指令與參數。
         * @param directory 執行的資料夾。
         * @param environment 完整的環境變數。
         * @param timeout 等指令結束的上限。
         * @return 標準輸出。指令無法啟動、逾時、被中斷或結束碼不是 0 時為 null。
         */
        internal fun run(command: List<String>, directory: File, environment: Map<String, String>, timeout: Duration): String? {
            val output = File.createTempFile("autotest-git", ".out")
            try {
                val process = runCatching {
                    ProcessBuilder(command)
                        .directory(directory)
                        .redirectOutput(output)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .apply {
                            environment().clear()
                            environment().putAll(environment)
                        }
                        .start()
                        .also { it.outputStream.close() }
                }.getOrNull() ?: return null
                val finished = try {
                    process.waitFor(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                } catch (interrupted: InterruptedException) {
                    process.destroyForcibly()
                    Thread.currentThread().interrupt()
                    return null
                }
                if (!finished) {
                    process.destroyForcibly()
                    return null
                }
                return output.readText().takeIf { process.exitValue() == 0 }
            } finally {
                output.delete()
            }
        }

        /** Git 用來覆寫儲存庫、工作樹與索引位置等設定的環境變數字首。 */
        private const val GIT_VARIABLE_PREFIX = "GIT_"

        /** 完整的提交雜湊。 */
        private val COMMIT = Regex("[0-9a-f]{40}")
    }
}
