package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.gradle.api.GradleException
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

/**
 * 一輪自動測試的清單與各段遊戲的執行紀錄。
 *
 * - 清單 `manifest.json` 由 [AutotestStartTask] 在任何遊戲啟動前寫出，記下這一輪的識別碼、開始時間與所測的版本（[AutotestRevision]）。
 * - 每段遊戲在清單旁的 `phases/<模組>-<段>.json` 記下自己的進度（遊戲端的 `AutotestRunEvidence`），欄位見 [PhaseRecord]。
 * - 檔案都以同一資料夾中的暫存檔整個取代，讀的一方只會讀到舊的或新的內容。
 */
internal object AutotestRun {
    /** 清單相對於根專案建置資料夾的路徑。 */
    const val MANIFEST_PATH: String = "autotest/run/manifest.json"

    /** 遊戲以這個系統屬性收到清單的路徑。 */
    const val MANIFEST_PROPERTY: String = "mahjongcraft.autotest.manifest"

    /** 各段紀錄所在的資料夾名稱，在清單旁。 */
    private const val PHASES_FOLDER = "phases"

    /** 報告已完整寫出的進度。 */
    const val FINISHED: String = "finished"

    /**
     * 一段遊戲執行的紀錄中，總報告與開始任務用到的欄位。
     *
     * @property runId 所屬的那一輪的識別碼。
     * @property target 模組名稱。
     * @property phase 哪一段。
     * @property pid 遊戲行程的 PID。
     * @property processStart 遊戲行程的啟動時間。作業系統沒有提供時為 null。
     * @property runDirectory 遊戲的執行目錄的絕對路徑。
     * @property state 進度：`launched`、`running` 或 [FINISHED]。
     * @property reportFolder 報告資料夾的絕對路徑。還沒有建立時為 null。
     */
    data class PhaseRecord(
        val runId: String,
        val target: String,
        val phase: String,
        val pid: Long,
        val processStart: Instant?,
        val runDirectory: String,
        val state: String,
        val reportFolder: String?,
    )

    /**
     * 一段的紀錄檔名稱，不含副檔名。
     *
     * @param target 模組名稱。
     * @param phase 哪一段。
     * @return 名稱，例如 `minecraft_v1.21.1_fabric-server-resume`。
     */
    fun recordName(target: String, phase: String): String = "$target-$phase"

    /**
     * 一段的紀錄檔。
     *
     * @param manifest 清單檔。
     * @param name 紀錄檔名稱（[recordName]）。
     * @return 紀錄檔。
     */
    fun recordFile(manifest: File, name: String): File = manifest.resolveSibling(PHASES_FOLDER).resolve("$name.json")

    /**
     * 讀清單中的識別碼。
     *
     * @param manifest 清單檔。
     * @return 識別碼。清單不存在或無法解讀時為 null。
     */
    fun readRunId(manifest: File): String? = readObject(manifest)?.get("runId")?.let { (it as? JsonPrimitive)?.content }

    /**
     * 讀一段的紀錄。
     *
     * @param file 紀錄檔。
     * @return 紀錄。不存在或缺少欄位時為 null。
     */
    fun readRecord(file: File): PhaseRecord? {
        val json = readObject(file) ?: return null
        return runCatching {
            PhaseRecord(
                runId = json.getValue("runId").jsonPrimitive.content,
                target = json.getValue("target").jsonPrimitive.content,
                phase = json.getValue("phase").jsonPrimitive.content,
                pid = checkNotNull(json.getValue("pid").jsonPrimitive.longOrNull),
                processStart = (json["processStart"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(Instant::parse),
                runDirectory = json.getValue("runDirectory").jsonPrimitive.content,
                state = json.getValue("state").jsonPrimitive.content,
                reportFolder = (json["reportFolder"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
            )
        }.getOrNull()
    }

    /**
     * 開始新的一輪：確認上一輪沒有還在執行的遊戲，清掉上一輪的紀錄，寫出新的清單。
     *
     * - 上一輪任何一段記下的行程仍以相同的啟動時間存在時，拒絕開始：那個遊戲可能寫進新的一輪，或還占著執行目錄。報告寫完之後
     *   遊戲仍在關閉中的情況也算。
     * - 記下的行程已經不在、或 PID 已被啟動時間不同的行程使用時，視為已結束。
     *
     * @param manifest 清單檔。
     * @param runId 新的一輪的識別碼。
     * @param startedAt 開始時間。
     * @param revision 這一輪所測的版本。
     * @throws GradleException 上一輪有遊戲還在執行時拋出。
     */
    fun start(manifest: File, runId: String, startedAt: Instant, revision: AutotestRevision) {
        val folder = manifest.parentFile
        val alive = folder.resolve(PHASES_FOLDER).listFiles { file -> file.extension == "json" }.orEmpty()
            .mapNotNull(::readRecord)
            .filter(::isAlive)
        if (alive.isNotEmpty()) {
            throw GradleException(
                "A game of the previous automated test run is still running: " +
                    alive.joinToString { "${it.target} ${it.phase} (pid ${it.pid})" } + ". Close it before starting another run.",
            )
        }
        folder.deleteRecursively()
        writeAtomically(
            file = manifest,
            text = buildJsonObject {
                put("runId", JsonPrimitive(runId))
                put("startedAt", JsonPrimitive(startedAt.toString()))
                put("revision", JsonPrimitive(revision.revision))
                put("worktree", JsonPrimitive(revision.worktree))
            }.toString(),
        )
    }

    /**
     * 以同一資料夾中的暫存檔整個取代檔案。不重試，失敗時拋出例外。
     *
     * @param file 目的檔案。
     * @param text 內容。
     */
    fun writeAtomically(file: File, text: String) {
        file.parentFile.mkdirs()
        val temporary = file.resolveSibling("${file.name}.tmp")
        temporary.writeText(text)
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /**
     * 紀錄的行程是否仍在執行：PID 存在，而且啟動時間與紀錄相同。
     *
     * @param record 紀錄。
     * @return 仍在執行時為 true。紀錄沒有啟動時間時，只看 PID 是否存在。
     */
    private fun isAlive(record: PhaseRecord): Boolean {
        val process = ProcessHandle.of(record.pid).orElse(null)?.takeIf(ProcessHandle::isAlive) ?: return false
        val expected = record.processStart ?: return true
        return process.info().startInstant().map { it == expected }.orElse(true)
    }

    /**
     * 讀 JSON 物件檔。
     *
     * @param file 檔案。
     * @return 物件。不存在或不是 JSON 物件時為 null。
     */
    private fun readObject(file: File): JsonObject? {
        if (!file.isFile) return null
        return runCatching { Json.parseToJsonElement(file.readText()).jsonObject }.getOrNull()
    }
}
