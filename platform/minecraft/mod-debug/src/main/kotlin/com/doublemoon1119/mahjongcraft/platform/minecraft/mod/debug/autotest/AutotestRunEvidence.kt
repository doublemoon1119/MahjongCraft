package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Clock

/**
 * 一輪自動測試的清單，由 Gradle 在啟動遊戲之前寫出。
 *
 * @property runId 這一輪的識別碼。
 * @property startedAt 這一輪開始的時間，ISO 8601 格式。
 * @property revision 這一輪所測的提交的完整雜湊。Gradle 取不到 Git 資訊時為 null。
 * @property worktree 這一輪開始時工作樹的狀態。
 */
@Serializable
internal data class AutotestRunManifest(val runId: String, val startedAt: String, val revision: String?, val worktree: AutotestWorktreeState)

/**
 * 一段遊戲執行的進度。
 */
@Serializable
internal enum class AutotestPhaseState {
    /** 遊戲已啟動並載入模組，還沒有報告資料夾。 */
    @SerialName("launched")
    LAUNCHED,

    /** 報告資料夾已建立，步驟正在執行。 */
    @SerialName("running")
    RUNNING,

    /** 報告已完整寫出。 */
    @SerialName("finished")
    FINISHED,
}

/**
 * 一段遊戲執行的紀錄，供總報告、開始任務與收集程式確認哪個行程屬於哪一輪、走到哪裡。CI 的監督程式只在期限到時保存一份副本。
 *
 * @property runId 所屬的那一輪的識別碼。
 * @property target 測試的模組名稱，例如 `minecraft_v1.21.1_fabric`。
 * @property phase 哪一段，例如 `client`、`server-start`、`server-resume`。
 * @property pid 遊戲行程的 PID。
 * @property processStart 遊戲行程的啟動時間，ISO 8601 格式。與 [pid] 一起確認行程，PID 被其他行程重複使用時啟動時間不同。
 *   作業系統沒有提供時為 null。
 * @property runDirectory 遊戲的執行目錄的絕對路徑，紀錄檔與崩潰報告在這裡。
 * @property state 進度。
 * @property reportFolder 報告資料夾的絕對路徑。還沒有建立時為 null。
 * @property updatedAt 最後更新的時間，ISO 8601 格式。
 */
@Serializable
internal data class AutotestPhaseRecord(
    val runId: String,
    val target: String,
    val phase: String,
    val pid: Long,
    val processStart: String?,
    val runDirectory: String,
    val state: AutotestPhaseState,
    val reportFolder: String?,
    val updatedAt: String,
)

/**
 * 這個遊戲行程在一輪自動測試中的紀錄。
 *
 * - 清單的位置由系統屬性 [MANIFEST_PROPERTY] 指定，識別碼在執行時從清單讀出。
 * - 紀錄寫在清單旁的 `phases/<模組>-<段>.json`，每次以暫存檔整個取代，讀的一方不會讀到寫一半的檔案。
 * - 寫入失敗時拋出例外，不重試；紀錄停在前一個進度。
 *
 * @property manifest 這一輪的清單。
 * @property recordFile 這一段的紀錄檔。
 * @property target 測試的模組名稱。
 * @property phase 哪一段。
 * @property clock 紀錄時間的時鐘。
 */
internal class AutotestRunEvidence private constructor(
    val manifest: AutotestRunManifest,
    private val recordFile: Path,
    private val target: String,
    private val phase: String,
    private val clock: Clock,
) {
    /** 這一輪的識別碼。 */
    val runId: String get() = manifest.runId

    /** 記下遊戲已啟動。 */
    fun launched() = write(AutotestPhaseState.LAUNCHED, reportFolder = null)

    /**
     * 記下報告資料夾已建立、步驟開始執行。
     *
     * @param reportFolder 報告資料夾。
     */
    fun running(reportFolder: Path) = write(AutotestPhaseState.RUNNING, reportFolder)

    /**
     * 記下報告已完整寫出。只在報告檔都寫好之後呼叫。
     *
     * @param reportFolder 報告資料夾。
     */
    fun finished(reportFolder: Path) = write(AutotestPhaseState.FINISHED, reportFolder)

    /**
     * 建立這一段的等待紀錄，寫在這一段的紀錄旁的 `<模組>-<段>-pending-waits.json`。
     *
     * @return 等待紀錄，還沒開始寫出。
     */
    fun pendingWaits(): AutotestPendingWaits = AutotestPendingWaits.toFile(
        file = recordFile.resolveSibling("$target-$phase${AutotestPendingWaits.FILE_SUFFIX}"),
        runId = runId,
        target = target,
        phase = phase,
        clock = clock,
    )

    /**
     * 寫出紀錄。
     *
     * @param state 進度。
     * @param reportFolder 報告資料夾。沒有時為 null。
     */
    @Synchronized
    private fun write(state: AutotestPhaseState, reportFolder: Path?) {
        val record = AutotestPhaseRecord(
            runId = runId,
            target = target,
            phase = phase,
            pid = ProcessHandle.current().pid(),
            processStart = ProcessHandle.current().info().startInstant().map { it.toString() }.orElse(null),
            runDirectory = Path.of("").toAbsolutePath().normalize().toString(),
            state = state,
            reportFolder = reportFolder?.toAbsolutePath()?.normalize()?.toString(),
            updatedAt = clock.instant().toString(),
        )
        writeAtomically(recordFile, JSON.encodeToString(AutotestPhaseRecord.serializer(), record))
    }

    companion object {
        /** 開發執行以這個系統屬性傳入清單的路徑。 */
        const val MANIFEST_PROPERTY: String = "mahjongcraft.autotest.manifest"

        /** 各段紀錄所在的資料夾名稱，在清單旁。 */
        private const val PHASES_FOLDER = "phases"

        /** 讀寫清單與紀錄用的 JSON 設定。 */
        private val JSON = Json { prettyPrint = true }

        /**
         * 開啟這一段的紀錄。
         *
         * @param target 測試的模組名稱。
         * @param phase 哪一段。
         * @param clock 紀錄時間的時鐘。
         * @return 紀錄。沒有指定清單時為 null。
         * @throws IllegalStateException 指定了清單但讀不到或內容無效時拋出。
         */
        fun open(target: String, phase: String, clock: Clock): AutotestRunEvidence? {
            val manifest = System.getProperty(MANIFEST_PROPERTY)?.let(Path::of) ?: return null
            return AutotestRunEvidence(
                manifest = readManifest(manifest),
                recordFile = recordFile(manifest = manifest, target = target, phase = phase),
                target = target,
                phase = phase,
                clock = clock,
            )
        }

        /**
         * 讀同一輪另一段的紀錄，例如伺服器第二段讀第一段的紀錄。
         *
         * @param target 測試的模組名稱。
         * @param phase 要讀的那一段。
         * @return 紀錄。沒有指定清單或那一段沒有紀錄時為 null。
         */
        fun readPhase(target: String, phase: String): AutotestPhaseRecord? {
            val manifest = System.getProperty(MANIFEST_PROPERTY)?.let(Path::of) ?: return null
            val file = recordFile(manifest = manifest, target = target, phase = phase)
            if (!Files.isRegularFile(file)) return null
            return JSON.decodeFromString(AutotestPhaseRecord.serializer(), Files.readString(file))
        }

        /**
         * 以同一資料夾中的暫存檔整個取代檔案，讀的一方只會讀到舊的或新的內容。不重試，失敗時拋出例外。
         *
         * @param file 目的檔案。
         * @param text 內容。
         */
        fun writeAtomically(file: Path, text: String) {
            Files.createDirectories(file.parent)
            val temporary = file.resolveSibling("${file.fileName}.tmp")
            Files.writeString(temporary, text)
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }

        /**
         * 讀清單。
         *
         * @param manifest 清單檔。
         * @return 清單。
         * @throws IllegalStateException 讀不到或內容無效時拋出。
         */
        private fun readManifest(manifest: Path): AutotestRunManifest {
            check(Files.isRegularFile(manifest)) { "The autotest run manifest $manifest does not exist" }
            return JSON.decodeFromString(AutotestRunManifest.serializer(), Files.readString(manifest))
        }

        /**
         * 一段的紀錄檔。
         *
         * @param manifest 清單檔。
         * @param target 測試的模組名稱。
         * @param phase 哪一段。
         * @return 紀錄檔。
         */
        private fun recordFile(manifest: Path, target: String, phase: String): Path = manifest.resolveSibling(PHASES_FOLDER).resolve("$target-$phase.json")
    }
}
