@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverDirectory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.minecraft.server.MinecraftServer
import java.nio.file.Files
import java.nio.file.Path

/**
 * 專用伺服器在存檔執行環境發布之後、started 之前啟動失敗時，執行環境照常撤除。
 *
 * - 只在帶 [ENABLED_PROPERTY] 的專用伺服器上執行，由 `autotestServerStartupFault` 任務啟動，與一般的伺服器自動測試分開。
 * - 伺服器即將啟動時，排在本體建立執行環境之後：確認這個伺服器的執行環境已經發布，記錄後丟出帶本輪識別碼的
 *   [AutotestInjectedStartupFailure]。啟動因此失敗，原版寫出崩潰報告並照常關閉伺服器。
 * - stopping 與 stopped 時排在事件路由之後：各自記錄執行環境是否已經撤除，連同本 mod 記錄的錯誤寫進報告。啟動失敗時原版的關服流程
 *   可能在途中出錯，排在關服最後的 stopped 不一定觸發，所以兩者都記錄，只作診斷。
 * - 存檔組裝時登記清理完成的觀測者：注入的那一次開啟清理完成時，以通知中的純值寫進報告，連同到那時為止本 mod 記錄的錯誤（例如停止
 *   步驟的失敗），不保存執行環境，也不依賴之後的載入器事件。
 * - 判定在伺服器程序結束後由驗收任務進行，這裡只寫出證據。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
internal class AutotestStartupFaultRunner(private val holder: WorldRuntimeHolder) {
    /** 記錄故障測試進度的 logger。 */
    private val logger = mahjongCraftLogger(AutotestStartupFaultRunner::class)

    /** 目前寫出的證據。注入之前為 null。 */
    private var report: AutotestStartupFaultReport? = null

    /**
     * 開始收集本 mod 記錄的錯誤，並向載入器登記伺服器即將啟動、started、stopping 與 stopped 的監聽器。需要在本體登記之後呼叫。
     *
     * @param events 載入器的伺服器事件。
     */
    fun register(events: ServerEvents) {
        AutotestErrorLog.install()
        events.onServerAboutToStart { server -> if (server.isDedicatedServer) inject(server) }
        events.onServerStarted { server ->
            if (!server.isDedicatedServer) return@onServerStarted
            update(server) { it.copy(started = true) }
            logger.error("The injected startup failure did not stop the server from starting; stopping it")
            server.halt(false)
        }
        events.onServerStopping { server ->
            if (server.isDedicatedServer) update(server) { it.copy(removedAtStopping = holder.findOwnedBy(server) == null, errors = it.errors + AutotestErrorLog.drain()) }
        }
        events.onServerStopped { server ->
            if (server.isDedicatedServer) update(server) { it.copy(removedAtStopped = holder.findOwnedBy(server) == null, errors = it.errors + AutotestErrorLog.drain()) }
        }
    }

    /**
     * 在組裝中的存檔登記清理完成的觀測者。只有專用伺服器需要。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    fun attachWorld(runtime: WorldRuntime) {
        val server = runtime.server
        if (!server.isDedicatedServer) return
        runtime.resources.onReleased { cleanup ->
            update(server) { current ->
                if (current.scopeId != cleanup.scopeId) return@update current
                current.copy(
                    errors = current.errors + AutotestErrorLog.drain(),
                    cleanup = AutotestStartupFaultCleanup(
                        removedFromHolder = cleanup.removedFromHolder,
                        scopeRetained = cleanup.scopeRetained,
                        failures = cleanup.failures,
                        lifecycleFailures = cleanup.lifecycleFailures,
                    ),
                )
            }
        }
    }

    /**
     * 確認執行環境已經發布並記錄，再丟出注入的例外。
     *
     * @param server 即將啟動的伺服器。
     * @throws AutotestInjectedStartupFailure 一律拋出，讓這次啟動失敗。
     */
    private fun inject(server: MinecraftServer) {
        val runId = Files.readString(runIdFile(server)).trim()
        val runtime = holder.findOwnedBy(server)?.takeIf { it.server === server }
        report = AutotestStartupFaultReport(
            runId = runId,
            injected = true,
            published = runtime != null,
            scopeId = runtime?.resources?.scopeId,
            cleanup = null,
            removedAtStopping = null,
            removedAtStopped = null,
            started = false,
            errors = emptyList(),
        )
        write(server)
        logger.info("Injecting a startup failure for run {}", runId)
        throw AutotestInjectedStartupFailure(runId)
    }

    /**
     * 更新並寫出報告。還沒注入時不寫。
     *
     * @param server 目前伺服器。
     * @param change 由目前報告得到新的報告。
     */
    private fun update(server: MinecraftServer, change: (AutotestStartupFaultReport) -> AutotestStartupFaultReport) {
        report = report?.let(change) ?: return
        write(server)
    }

    /**
     * 寫出目前的報告。
     *
     * @param server 目前伺服器。
     */
    private fun write(server: MinecraftServer) {
        val file = outputDirectory(server).resolve(REPORT_FILE)
        Files.createDirectories(file.parent)
        Files.writeString(file, JSON.encodeToString(AutotestStartupFaultReport.serializer(), checkNotNull(report)))
    }

    /** 啟用條件與檔案位置。 */
    companion object {
        /** 開發執行以這個系統屬性啟用故障測試。 */
        private const val ENABLED_PROPERTY = "mahjongcraft.autotest.startupFault"

        /** 故障測試在執行目錄中的資料夾。準備任務在這裡寫入本輪識別碼，驗收任務在這裡讀報告。 */
        private const val OUTPUT_FOLDER = "autotest-startup-fault"

        /** 準備任務寫入本輪識別碼的檔名。 */
        private const val RUN_ID_FILE = "run-id.txt"

        /** 報告的檔名。 */
        private const val REPORT_FILE = "report.json"

        /** 報告的 JSON 格式。 */
        private val JSON = Json { prettyPrint = true }

        /** @return 這次執行要做故障測試時為 true。 */
        fun requested(): Boolean = System.getProperty(ENABLED_PROPERTY).toBoolean()

        /**
         * @param server 目前伺服器。
         * @return 故障測試的資料夾。
         */
        private fun outputDirectory(server: MinecraftServer): Path = serverDirectory(server).resolve(OUTPUT_FOLDER)

        /**
         * @param server 目前伺服器。
         * @return 本輪識別碼的檔案。
         */
        private fun runIdFile(server: MinecraftServer): Path = outputDirectory(server).resolve(RUN_ID_FILE)
    }
}

/**
 * 啟動故障測試寫出的證據。驗收任務以相同的欄位名稱讀取。
 *
 * @property runId 本輪識別碼。
 * @property injected 是否已經注入失敗。
 * @property published 注入時這個伺服器的執行環境是否已經發布。
 * @property scopeId 注入時這次開啟的 Koin scope ID。沒有發布時為 null。
 * @property cleanup 這次開啟清理完成時的結果。還沒清理時為 null。
 * @property removedAtStopping stopping 之後執行環境是否已經撤除。沒有 stopping 時為 null。
 * @property removedAtStopped stopped 之後執行環境是否已經撤除。沒有 stopped 時為 null。
 * @property started 伺服器是否意外進入 started。
 * @property errors 本 mod 記錄的錯誤，依發生順序。
 */
@Serializable
internal data class AutotestStartupFaultReport(
    val runId: String,
    val injected: Boolean,
    val published: Boolean,
    val scopeId: String?,
    val cleanup: AutotestStartupFaultCleanup?,
    val removedAtStopping: Boolean?,
    val removedAtStopped: Boolean?,
    val started: Boolean,
    val errors: List<String>,
)

/**
 * 注入的那一次開啟清理完成時的結果。驗收任務以相同的欄位名稱讀取。
 *
 * @property removedFromHolder 清理時是否由它自己從發布槽撤除。
 * @property scopeRetained 清理後 Koin 是否仍保留這個 scope ID。
 * @property failures 清理中發生的失敗摘要。
 * @property lifecycleFailures 同一次生命週期處理中、清理之前已收集的失敗摘要。
 */
@Serializable
internal data class AutotestStartupFaultCleanup(
    val removedFromHolder: Boolean,
    val scopeRetained: Boolean,
    val failures: List<String>,
    val lifecycleFailures: List<String>,
)

/**
 * 啟動故障測試注入的例外。訊息帶本輪識別碼，驗收任務以它在崩潰報告中找到這次注入。
 *
 * @param runId 本輪識別碼。
 */
internal class AutotestInjectedStartupFailure(runId: String) : IllegalStateException("Injected startup failure for autotest run $runId")
