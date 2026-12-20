package com.doublemoon1119.mahjongcraft.buildlogic

import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import kotlinx.kover.gradle.plugin.dsl.KoverVersions
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.JavaExec
import org.gradle.kotlin.dsl.configure
import org.gradle.process.CommandLineArgumentProvider
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** 執行任務的 Kover 原始紀錄與參數檔所在的資料夾，位在模組的 build 資料夾中。 */
private const val RUN_COVERAGE_DIRECTORY: String = "kover/runs"

/** 解析 Kover 量測 agent 的設定名稱。 */
private const val RUN_COVERAGE_AGENT_CONFIGURATION: String = "coverageRunAgent"

/** 量測的類別：MahjongCraft 自己的程式。 */
private const val MEASURED_CLASSES_PATTERN: String = "com.doublemoon1119.mahjongcraft.*"

/**
 * 在開啟 [COVERAGE_PROPERTY] 時，量測一個 [JavaExec] 執行任務（例如自動測試的遊戲）跑過的程式，併入根專案的合併報告。
 *
 * - 執行的 JVM 帶著與 Kover 相同版本的量測 agent，結束時把原始紀錄寫到 `build/kover/runs/<任務名稱>.ic`。
 * - 只量測 MahjongCraft 自己的類別，不量測 [DEBUG_CLASSES_PATTERN] 的 debug 程式。
 * - 每次實際執行前刪除上一次的紀錄。
 * - 根專案的合併報告排在這個任務之後，把紀錄與單元測試的結果合在一起。只有這個任務在同一次建置的任務圖中時才併入它的
 *   紀錄，所以只產生報告的建置不會算進先前執行留下的紀錄。執行沒有留下紀錄時，報告照常產生，只是不含它。
 * - 沒有開啟時不做任何事，平常的執行不帶 agent。
 *
 * @param taskName 執行任務的名稱。
 */
fun Project.measureRunCoverage(taskName: String) {
    if (!coverageEnabled()) return
    val agent = configurations.maybeCreate(RUN_COVERAGE_AGENT_CONFIGURATION).apply {
        isCanBeConsumed = false
        isCanBeResolved = true
    }
    if (agent.dependencies.isEmpty()) dependencies.add(agent.name, "org.jetbrains.kotlinx:kover-jvm-agent:${KoverVersions.version}")
    val directory = layout.buildDirectory.dir(RUN_COVERAGE_DIRECTORY).get().asFile
    val binary = directory.resolve("$taskName.ic")
    val arguments = directory.resolve("$taskName.args")
    val agentFiles: FileCollection = agent
    val run = tasks.named(taskName, JavaExec::class.java) {
        jvmArgumentProviders += RunCoverageAgentArgument(agentFiles, arguments)
        doFirst {
            binary.delete()
            directory.mkdirs()
            arguments.writeText(
                text = listOf(
                    "report.file=${binary.absolutePath}",
                    "include=$MEASURED_CLASSES_PATTERN",
                    "exclude=$DEBUG_CLASSES_PATTERN",
                ).joinToString(separator = "\n", postfix = "\n"),
            )
        }
    }
    val runPath = if (path == Project.PATH_SEPARATOR) "$path$taskName" else "$path${Project.PATH_SEPARATOR}$taskName"
    val runInGraph = AtomicBoolean(false)
    gradle.taskGraph.whenReady { runInGraph.set(hasTask(runPath)) }
    rootProject.pluginManager.withPlugin(KOVER_PLUGIN_ID) {
        rootProject.extensions.configure<KoverProjectExtension> {
            reports.total.additionalBinaryReports.addAll(provider { if (runInGraph.get()) setOf(binary) else emptySet() })
        }
        rootProject.tasks.matching { it.name.startsWith("kover") }.configureEach { mustRunAfter(run) }
    }
}

/**
 * 執行 JVM 的量測 agent 參數。
 *
 * @property agent agent 的 JAR，列為輸入。
 * @property arguments agent 讀取的參數檔；位置不影響執行結果，所以不列為輸入。
 */
internal class RunCoverageAgentArgument(
    @get:Classpath val agent: FileCollection,
    @get:Internal val arguments: File,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-javaagent:${agent.singleFile.absolutePath}=file:${arguments.absolutePath}")
}
