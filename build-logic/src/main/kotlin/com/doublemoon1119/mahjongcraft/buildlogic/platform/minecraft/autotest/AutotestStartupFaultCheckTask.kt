package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * 啟動故障測試的驗收：伺服器程序結束後，依執行目錄中的報告與崩潰報告判定，不看伺服器的結束碼。
 *
 * @property runDirectory 啟動故障測試的執行目錄。
 */
@DisableCachingByDefault(because = "Checks the files a game run just wrote")
abstract class AutotestStartupFaultCheckTask : DefaultTask() {
    @get:Internal
    abstract val runDirectory: DirectoryProperty

    /**
     * 判定這一輪的證據。
     *
     * @throws GradleException 有任何一項沒有通過時拋出，訊息列出全部沒通過的項目。
     */
    @TaskAction
    fun check() {
        val failures = AutotestStartupFault.failures(runDirectory.get().asFile)
        if (failures.isNotEmpty()) throw GradleException("The startup fault test failed:\n" + failures.joinToString("\n") { "- $it" })
        logger.lifecycle("The startup fault test passed: the world runtime opened, the startup failed and the runtime was removed")
    }
}
