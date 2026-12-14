package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.util.UUID

/**
 * 啟動故障測試開機前，準備它專用的執行目錄。
 *
 * - 與伺服器自動測試相同地刪掉上次的測試世界，寫入固定的伺服器設定與 EULA 同意。
 * - 刪掉上次的崩潰報告與故障測試資料夾，再寫入本輪識別碼。伺服器與驗收任務都以這個識別碼確認證據屬於本輪。
 *
 * @property runDirectory 啟動故障測試的執行目錄。
 * @property port 伺服器使用的連接埠。
 */
@DisableCachingByDefault(because = "Deletes and rewrites a local run directory")
abstract class PrepareAutotestStartupFaultTask : DefaultTask() {
    @get:Internal
    abstract val runDirectory: DirectoryProperty

    @get:Internal
    abstract val port: Property<Int>

    /** 重設執行目錄並寫入本輪識別碼。 */
    @TaskAction
    fun prepare() {
        val directory = runDirectory.get().asFile
        directory.resolve(AutotestStartupFault.CRASH_REPORT_FOLDER).deleteRecursively()
        val output = directory.resolve(AutotestStartupFault.OUTPUT_FOLDER)
        output.deleteRecursively()
        PrepareAutotestServerTask.prepareDirectory(directory = directory, port = port.get(), logger = logger)
        output.mkdirs()
        output.resolve(AutotestStartupFault.RUN_ID_FILE).writeText(UUID.randomUUID().toString())
    }
}
