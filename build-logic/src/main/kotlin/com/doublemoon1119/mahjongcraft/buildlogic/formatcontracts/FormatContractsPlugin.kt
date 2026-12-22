package com.doublemoon1119.mahjongcraft.buildlogic.formatcontracts

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest

/**
 * 比對與更新已提交的格式檔：存檔與網路格式的結構檔與標準範例。
 *
 * - 測試以環境變數取得格式檔資料夾與更新模式，讓共用程式碼的測試也能讀取。
 * - 一般測試任務一律只比對，不論帶了什麼參數都不會改寫檔案。格式檔資料夾登記為測試輸入，檔案一改測試就會重跑。
 * - 另外登記 `updateFormatContracts`：沿用測試任務的 class、classpath、JVM 參數、系統屬性、工作目錄與測試框架，只跑格式
 *   測試並改為寫入。它不會被快取，`check` 也不依賴它。
 * - 沿用的工作目錄由 `updateFormatContracts` 自行建立。測試任務取自快取、沒有實際執行時，這個資料夾不存在，測試程序無法啟動。
 */
class FormatContractsPlugin : Plugin<Project> {
    /**
     * 建立設定並接上 Kotlin 外掛的測試任務。
     *
     * @param project 擁有格式的模組。
     */
    override fun apply(project: Project) = with(project) {
        val formatContracts = extensions.create<FormatContractsExtension>("formatContracts")
        formatContracts.directory.convention(layout.projectDirectory.dir(DEFAULT_DIRECTORY))
        formatContracts.updatable.convention(true)

        val directory = formatContracts.directory
        tasks.withType<Test>().configureEach {
            // 路徑本身不影響測試結果，因此在執行前才設定，不列為任務輸入；資料夾內容另外登記為輸入。
            doFirst { (this as Test).environment(DIRECTORY_VARIABLE, directory.get().asFile.absolutePath) }
            inputs.files(formatContractFiles(formatContracts))
                .withPropertyName("formatContracts")
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
        // wasmJs 目標的測試在 Node 上執行，同樣比對格式檔；更新格式檔只由 JVM 測試負責。
        tasks.withType<KotlinJsTest>().configureEach {
            doFirst { (this as KotlinJsTest).environment(DIRECTORY_VARIABLE, directory.get().asFile.absolutePath) }
            inputs.files(formatContractFiles(formatContracts))
                .withPropertyName("formatContracts")
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") { registerUpdate(formatContracts, sourceTestTask = "jvmTest") }
        pluginManager.withPlugin("org.jetbrains.kotlin.jvm") { registerUpdate(formatContracts, sourceTestTask = "test") }
    }

    /**
     * 格式檔資料夾中的所有檔案。
     *
     * @param formatContracts 格式檔設定。
     * @return 檔案集合，資料夾不存在時為空。
     */
    private fun Project.formatContractFiles(formatContracts: FormatContractsExtension): FileCollection =
        files(formatContracts.directory.map { directory -> fileTree(directory) })

    /**
     * 登記 `updateFormatContracts`。
     *
     * @param formatContracts 格式檔設定。
     * @param sourceTestTask 要沿用設定的測試任務名稱。
     */
    private fun Project.registerUpdate(formatContracts: FormatContractsExtension, sourceTestTask: String) {
        val updatable = formatContracts.updatable
        tasks.register<Test>(UPDATE_TASK) {
            group = "verification"
            description = "Rewrites the committed format structure files and golden samples from the current code."
            val source = tasks.named(sourceTestTask, Test::class.java).get()
            testClassesDirs = source.testClassesDirs
            classpath = source.classpath
            jvmArgs(source.jvmArgs)
            systemProperties(source.systemProperties)
            workingDir = source.workingDir
            doFirst { workingDir.mkdirs() }
            if (source.options is JUnitPlatformOptions) useJUnitPlatform() else useJUnit()
            filter.includeTestsMatching("*FormatSnapshotTest")
            filter.includeTestsMatching("*FormatSampleTest")
            environment(UPDATE_VARIABLE, "true")
            outputs.upToDateWhen { false }
            outputs.cacheIf { false }
            // 共用格式檔的其他版本只比對，不寫入；build script 在套用外掛之後才設定，因此執行時才判斷。
            onlyIf("this module writes its format contracts") { updatable.get() }
        }
    }

    private companion object {
        /** 格式檔的預設資料夾，相對於模組資料夾。 */
        const val DEFAULT_DIRECTORY: String = "format"

        /** 更新格式檔的任務名稱。 */
        const val UPDATE_TASK: String = "updateFormatContracts"

        /** 測試讀取格式檔資料夾的環境變數，與 `FormatContractFiles` 一致。 */
        const val DIRECTORY_VARIABLE: String = "MAHJONGCRAFT_FORMAT_CONTRACTS_DIRECTORY"

        /** 測試改寫格式檔的環境變數，與 `FormatContractFiles` 一致。 */
        const val UPDATE_VARIABLE: String = "MAHJONGCRAFT_FORMAT_CONTRACTS_UPDATE"
    }
}
