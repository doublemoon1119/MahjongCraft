package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 驗證根專案的自動測試總任務。
 *
 * - `autotestServer` 不需要任何開關，只執行並判定伺服器自動測試。
 * - `autotestClient` 要開關，只執行並判定用戶端自動測試。
 * - `autotest` 要開關，涵蓋用戶端與伺服器。
 */
class AutotestAggregateTest {
    /** 伺服器報告通過時總任務成功，不需要開關，而且不啟動用戶端與平常的開發伺服器。 */
    @Test
    fun `server aggregate runs only the server test without a switch`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotestServer", "-PfakeServerStatus=passed").build()

        assertTrue(result.ran(":minecraft_test_fabric:runAutotestServerStart"), result.output)
        assertTrue(result.ran(":minecraft_test_fabric:runAutotestServerResume"), result.output)
        assertFalse(result.ran(":minecraft_test_fabric:runClient"), result.output)
        assertFalse(result.ran(":minecraft_test_fabric:runServer"), result.output)
        assertTrue(summary(root).contains("- PASSED minecraft_test_fabric server"), summary(root))
    }

    /** 總報告資料夾收有伺服器的報告與這次執行寫出的紀錄檔，上傳一個資料夾就包含全部。 */
    @Test
    fun `server aggregate collects the report and the logs beside the summary`() = withFixture(withLoader = true) { root ->
        runner(root, "autotestServer", "-PfakeServerStatus=failed").buildAndFail()

        val collected = summaryFile(root).parentFile.resolve("minecraft_test_fabric-server")
        assertTrue(collected.resolve("report.json").isFile, "The server report was not collected")
        assertTrue(collected.resolve("logs/latest.log").isFile, "The server log was not collected")
    }

    /** 伺服器報告未通過時總任務失敗。 */
    @Test
    fun `server aggregate fails when the server report did not pass`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotestServer", "-PfakeServerStatus=failed").buildAndFail()

        assertTrue(result.output.contains("Automated tests did not pass: minecraft_test_fabric server failed"), result.output)
    }

    /** 伺服器沒有寫出報告時總任務失敗。 */
    @Test
    fun `server aggregate fails when the server wrote no report`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotestServer").buildAndFail()

        assertTrue(result.output.contains("Automated tests did not pass: minecraft_test_fabric server missing"), result.output)
    }

    /** 所選目標沒有伺服器自動測試時，總任務成功並寫明沒有要執行的測試。 */
    @Test
    fun `server aggregate passes when no module has a server test`() = withFixture(withLoader = false) { root ->
        runner(root, "autotestServer").build()

        assertTrue(summary(root).contains(AutotestSummary.NOTHING_TO_RUN), summary(root))
    }

    /** 沒有開啟自動測試時不登記總任務 `autotest`。 */
    @Test
    fun `full aggregate is not registered without the switch`() = withFixture(withLoader = true) { root ->
        val rootTasks = runner(root, "tasks", "--all").build().output.lines()

        assertFalse(rootTasks.any { it.startsWith("autotest ") }, rootTasks.joinToString("\n"))
        assertTrue(rootTasks.any { it.startsWith("autotestServer ") }, rootTasks.joinToString("\n"))
    }

    /** 沒有開啟自動測試時不登記總任務 `autotestClient`。 */
    @Test
    fun `client aggregate is not registered without the switch`() = withFixture(withLoader = true) { root ->
        val rootTasks = runner(root, "tasks", "--all").build().output.lines()

        assertFalse(rootTasks.any { it.startsWith("autotestClient ") }, rootTasks.joinToString("\n"))
    }

    /** 用戶端報告通過時總任務成功，而且不啟動伺服器，總報告與用戶端的紀錄檔收在一起。 */
    @Test
    fun `client aggregate runs only the client test`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotestClient", "-PmahjongcraftAutotest=true", "-PfakeClientStatus=passed").build()

        assertTrue(result.ran(":minecraft_test_fabric:runClient"), result.output)
        assertFalse(result.ran(":minecraft_test_fabric:runAutotestServerStart"), result.output)
        assertTrue(summary(root, folder = "autotest-client").contains("- PASSED minecraft_test_fabric client"), summary(root, folder = "autotest-client"))
        val collected = summaryFile(root, folder = "autotest-client").parentFile.resolve("minecraft_test_fabric-client")
        assertTrue(collected.resolve("logs/latest.log").isFile, "The client log was not collected")
    }

    /** 用戶端報告未通過時總任務失敗。 */
    @Test
    fun `client aggregate fails when the client report did not pass`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotestClient", "-PmahjongcraftAutotest=true", "-PfakeClientStatus=failed").buildAndFail()

        assertTrue(result.output.contains("Automated tests did not pass: minecraft_test_fabric client failed"), result.output)
    }

    /** 用戶端沒有寫出報告時總任務失敗。 */
    @Test
    fun `client aggregate fails when the client wrote no report`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotestClient", "-PmahjongcraftAutotest=true").buildAndFail()

        assertTrue(result.output.contains("Automated tests did not pass: minecraft_test_fabric client missing"), result.output)
    }

    /** 指定的識別碼成為這一輪的識別碼，總報告與 `summary.json` 都記下它。 */
    @Test
    fun `the given run id names the run`() = withFixture(withLoader = true) { root ->
        runner(root, "autotestServer", "-PfakeServerStatus=passed", "-PmahjongcraftAutotestRunId=ci-7").build()

        assertTrue(summary(root).contains("- Run: ci-7"), summary(root))
        assertTrue(summaryFile(root).resolveSibling("summary.json").readText().contains("\"runId\":\"ci-7\""))
    }

    /** 上一輪留下的報告與紀錄不算這一輪：再執行一次而遊戲沒有寫出報告時，總任務記為沒有報告。 */
    @Test
    fun `a report left by the previous run does not count`() = withFixture(withLoader = true) { root ->
        runner(root, "autotestServer", "-PfakeServerStatus=passed").build()

        val result = runner(root, "autotestServer").buildAndFail()

        assertTrue(result.output.contains("Automated tests did not pass: minecraft_test_fabric server missing"), result.output)
    }

    /** 設定快取命中時仍開始新的一輪：第二次執行重用快取，但識別碼不同，總報告也找得到報告。 */
    @Test
    fun `a configuration cache hit still starts a fresh run`() = withFixture(withLoader = true) { root ->
        val first = runner(root, "autotestServer", "-PfakeServerStatus=passed", "--configuration-cache").build()
        val second = runner(root, "autotestServer", "-PfakeServerStatus=passed", "--configuration-cache").build()

        assertTrue(second.output.contains("Reusing configuration cache"), second.output)
        val runIds = listOf(first, second).map { result -> Regex("""Automated test run (\S+)""").find(result.output)?.groupValues?.get(1) }
        assertTrue(runIds.all { it != null } && runIds[0] != runIds[1], runIds.toString())
        val summaries = root.resolve("build/reports/autotest-server").walkTopDown().filter { it.name == "summary.json" }.map(File::readText).toList()
        assertTrue(summaries.any { it.contains("\"runId\":\"${runIds[1]}\"") && it.contains("\"complete\":true") }, summaries.toString())
    }

    /**
     * 比對任務經過設定快取仍依目錄順序取目標，每個屬性都影響結果：
     *
     * - 目錄刻意不依字母順序；第二次執行重用快取，預期的目標與範圍不變。
     * - 換宣告的目標或釘選的提交，結果跟著改變。
     */
    @Test
    fun `the comparison keeps catalog order and properties through the configuration cache`() = withFixture(withLoader = false) { root ->
        val catalog = root.resolve("gradle/platform/test/v1/targets.toml").apply { parentFile.mkdirs() }
        catalog.writeText(
            buildString {
                appendLine("schema-version = 1")
                for (loader in listOf("zeta", "alpha")) {
                    root.resolve("platform/test/v1/$loader").mkdirs()
                    appendLine()
                    appendLine("[[targets]]")
                    appendLine("id = \"test-v1-$loader\"")
                    appendLine("platform = \"test\"")
                    appendLine("release-train = \"minecraft-mod\"")
                    appendLine("java-toolchain = 17")
                    appendLine("java-release = 17")
                    appendLine("runtime-environments = [\"jvm\"]")
                    appendLine("modules = [\"platform/test/v1/$loader\"]")
                    appendLine()
                    appendLine("[targets.attributes]")
                    appendLine("loader = \"$loader\"")
                }
            },
        )
        val output = root.resolve("build/reports/autotest-compare")
        var json = ""
        // 每次執行都必須新增恰好一個結果資料夾；讀的是這一次的結果。
        val compare = { extra: List<String> ->
            val before = output.listFiles().orEmpty().toSet()
            val result = runner(root, "compareAutotestServerRuns", "-PmahjongcraftCompareA=a", "-PmahjongcraftCompareB=b", "-PmahjongcraftCompareModes=normal,accelerated", "--configuration-cache", *extra.toTypedArray())
                .buildAndFail()
            val added = output.listFiles().orEmpty().toSet() - before
            assertTrue(added.size == 1, "$added")
            json = added.single().resolve("compare.json").readText()
            result
        }
        compare(emptyList())
        val first = json
        val second = compare(emptyList())
        assertTrue(second.output.contains("Reusing configuration cache"), second.output)
        for (report in listOf(first, json)) {
            assertTrue(report.contains("\"scope\":\"all\"") && report.contains("\"declaredTargets\":[\"test-v1-zeta\",\"test-v1-alpha\"]"), report)
            assertTrue(report.contains("\"expectedTargets\":[\"test_v1_zeta\",\"test_v1_alpha\"]") && report.contains("compared with test_v1_zeta"), report)
        }
        compare(listOf("-PmahjongcraftCompareTargets=test-v1-alpha"))
        assertTrue(json.contains("\"scope\":\"partial\"") && json.contains("\"expectedTargets\":[\"test_v1_alpha\"]"), json)
        compare(listOf("-PmahjongcraftCompareRevision=abc"))
        assertTrue(json.contains("not a full commit hash"), json)
    }

    /** 單獨執行遊戲任務時也開始新的一輪，寫出清單。 */
    @Test
    fun `a game task run alone starts a run`() = withFixture(withLoader = true) { root ->
        val result = runner(root, ":minecraft_test_fabric:runClient", "-PmahjongcraftAutotest=true").build()

        assertTrue(result.ran(":autotestStart"), result.output)
        assertTrue(root.resolve("build/autotest/run/manifest.json").isFile)
    }

    /** `autotest` 執行用戶端與伺服器，並彙整兩者的報告。 */
    @Test
    fun `full aggregate still runs and summarizes both sides`() = withFixture(withLoader = true) { root ->
        val result = runner(root, "autotest", "-PmahjongcraftAutotest=true", "-PfakeServerStatus=passed", "-PfakeClientStatus=passed").build()

        assertTrue(result.ran(":minecraft_test_fabric:runClient"), result.output)
        assertTrue(result.ran(":minecraft_test_fabric:runAutotestServerStart"), result.output)
        val summary = summary(root, folder = "autotest")
        assertTrue(summary.contains("- PASSED minecraft_test_fabric client"), summary)
        assertTrue(summary.contains("- PASSED minecraft_test_fabric server"), summary)
    }

    /**
     * 這次建置是否執行了某個任務。
     *
     * @receiver 建置結果。
     * @param path 任務路徑。
     * @return 執行過時為 true。
     */
    private fun BuildResult.ran(path: String): Boolean = task(path) != null

    /**
     * 讀取總任務寫出的總報告。
     *
     * @param root fixture 根目錄。
     * @param folder 總報告的根資料夾名稱。
     * @return 總報告的內容。
     */
    private fun summary(root: File, folder: String = "autotest-server"): String = summaryFile(root, folder).readText()

    /**
     * 總任務寫出的總報告檔案。
     *
     * @param root fixture 根目錄。
     * @param folder 總報告的根資料夾名稱。
     * @return 總報告檔案。
     */
    private fun summaryFile(root: File, folder: String = "autotest-server"): File =
        root.resolve("build/reports/$folder").walkTopDown().single { it.name == "summary.md" }

    /**
     * 建立 fixture。載入器模組以假的遊戲執行任務代替真正的遊戲，依 Gradle 屬性寫出報告：
     *
     * - 假的遊戲讀這一輪的清單，報告與紀錄都帶這一輪的識別碼。
     * - `fakeServerStatus`：`runAutotestServerStart` 寫出這個結果的伺服器報告與第二段的紀錄，沒有指定時都不寫。
     * - 這兩個任務都在執行目錄的 `logs` 寫一份紀錄檔。
     * - `fakeClientStatus`：`runClient` 寫出這個結果的用戶端報告與紀錄，沒有指定時都不寫。
     *
     * @param root fixture 根目錄。
     * @param withLoader 是否加入有用戶端與伺服器自動測試的載入器模組。
     */
    private fun prepareFixture(root: File, withLoader: Boolean) {
        root.resolve("gradle/libs.versions.toml").apply { parentFile.mkdirs() }.writeText(
            """
            [versions]
            core-java-toolchain = "17"
            core-java-release = "17"
            kotlin-api-version = "2.4"
            """.trimIndent() + "\n",
        )
        root.resolve("docs/assets/branding/logo.png").apply { parentFile.mkdirs() }.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47))
        root.resolve("settings.gradle").writeText(
            buildString {
                appendLine("rootProject.name = \"autotest-aggregate-fixture\"")
                if (withLoader) {
                    appendLine("include(\":minecraft_test_fabric\")")
                    appendLine("project(\":minecraft_test_fabric\").projectDir = file(\"platform/v1.20.1/fabric\")")
                    appendLine("gradle.ext.set(\"mahjongcraft.targetJavaToolchain\", [\":minecraft_test_fabric\": 17])")
                    appendLine("gradle.ext.set(\"mahjongcraft.targetJavaRelease\", [\":minecraft_test_fabric\": 17])")
                    appendLine("gradle.ext.set(\"mahjongcraft.targetIndex\", [\":minecraft_test_fabric\": 0])")
                }
            },
        )
        root.resolve("build.gradle").writeText(
            """
            plugins {
                // 只為了讓根專案的建置腳本讀得到 build-logic 的類別，不套用到根專案。
                id("mahjongcraft.minecraft-loader") apply false
            }

            version = "0.0.0-dev"
            ext.projectId = "mahjongcraft"
            ext.projectDisplayName = "MahjongCraft"
            com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.AutotestAggregationKt.registerAutotestAggregate(project)
            """.trimIndent() + "\n",
        )
        if (!withLoader) return
        root.resolve("platform/v1.20.1/fabric/build.gradle").apply { parentFile.mkdirs() }.writeText(
            """
            plugins {
                id("mahjongcraft.minecraft-loader")
            }

            def manifest = rootProject.layout.buildDirectory.file("autotest/run/manifest.json").get().asFile
            def fakeRun = { String name, String side, String statusProperty, String phase ->
                def status = providers.gradleProperty(statusProperty).orNull
                def reports = layout.projectDirectory.dir("run/autotest-" + side + "/autotest").asFile
                def logs = layout.projectDirectory.dir("run/autotest-" + side + "/logs").asFile
                tasks.register(name) {
                    doLast {
                        logs.mkdirs()
                        new File(logs, "latest.log").text = "started"
                        if (status != null) {
                            def runId = new groovy.json.JsonSlurper().parse(manifest).runId
                            def folder = new File(reports, "$REPORT_FOLDER")
                            folder.mkdirs()
                            new File(folder, "report.json").text = groovy.json.JsonOutput.toJson(
                                [target: "minecraft_test_fabric", runId: runId, status: status, notes: [], steps: []]
                            )
                            new File(folder, "report.md").text = "# Report"
                            def record = new File(manifest.parentFile, "phases/minecraft_test_fabric-" + phase + ".json")
                            record.parentFile.mkdirs()
                            record.text = groovy.json.JsonOutput.toJson([
                                // 這個 PID 屬於啟動時間不同的行程，下一輪不會當成還在執行的遊戲。
                                runId: runId, target: "minecraft_test_fabric", phase: phase, pid: ProcessHandle.current().pid(),
                                processStart: "2000-01-01T00:00:00Z",
                                runDirectory: logs.parentFile.absolutePath, state: "finished", reportFolder: folder.absolutePath,
                                updatedAt: "2099-01-01T00:00:00Z",
                            ])
                        }
                    }
                }
            }
            fakeRun("runClient", "client", "fakeClientStatus", "client")
            // 伺服器測試以第二段的紀錄結束；假的第一段直接寫出第二段的紀錄。
            fakeRun("runAutotestServerStart", "server", "fakeServerStatus", "server-resume")
            tasks.register("runAutotestServerResume")
            tasks.register("runServer")

            com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.AutotestRunSupportKt.registerAutotestClientTasks(project, "runClient")
            com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.AutotestRunSupportKt.registerAutotestServerTasks(project, "runAutotestServerStart", "runAutotestServerResume")
            """.trimIndent() + "\n",
        )
    }

    /**
     * 建立執行 fixture 的 Gradle runner。
     *
     * @param root fixture 根目錄。
     * @param arguments 任務與 Gradle 屬性。
     * @return runner。
     */
    private fun runner(root: File, vararg arguments: String): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .withArguments(*arguments, "--stacktrace")
        .forwardOutput()

    /**
     * 建立並清理一次性的 fixture 專案。
     *
     * @param withLoader 是否加入有用戶端與伺服器自動測試的載入器模組。
     * @param block 使用 fixture 根目錄的測試動作。
     */
    private fun withFixture(withLoader: Boolean, block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-autotest-aggregate").toFile().apply {
            try {
                prepareFixture(this, withLoader)
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }

    private companion object {
        /** 假報告的資料夾名稱：符合報告時間的格式，而且晚於任何一次測試的開始時間。 */
        const val REPORT_FOLDER = "2099-01-01_00-00-00"
    }
}
