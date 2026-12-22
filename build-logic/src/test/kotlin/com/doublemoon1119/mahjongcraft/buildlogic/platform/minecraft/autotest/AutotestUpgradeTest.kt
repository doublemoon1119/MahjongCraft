package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import org.gradle.api.GradleException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 升級測試的來源確認與報告判定。 */
class AutotestUpgradeTest {
    /** 開啟地圖的 target。 */
    private val target = PlatformTarget(
        id = "minecraft-v1.21.1-fabric",
        platform = "minecraft",
        releaseTrain = "minecraft-mod",
        javaToolchain = 21,
        javaRelease = 21,
        runtimeEnvironments = setOf("jvm"),
        modules = emptyList(),
        attributes = emptyMap(),
        upgradeSources = listOf("minecraft-v1.20.1-fabric"),
    )

    /** 來源必須指定，而且列在 target 的升級來源。 */
    @Test
    fun `source must be one of the target's upgrade sources`() {
        assertEquals("minecraft-v1.20.1-fabric", upgradeSource(" minecraft-v1.20.1-fabric ", target))
        assertFailsWith<GradleException> { upgradeSource(null, target) }
        assertFailsWith<GradleException> { upgradeSource("minecraft-v1.20.1-forge", target) }
    }

    /** 本輪、同一段而且全部通過的報告沒有失敗原因。 */
    @Test
    fun `passing report has no failures`() {
        assertEquals(emptyList(), upgradeReportFailures(report(runId = "run", phase = "check", passed = true), runId = "run", phase = "check"))
    }

    /** 別輪或別段的報告、沒通過的檢查與沒跑完的一段各自列出原因；讀不懂的報告也是失敗。 */
    @Test
    fun `failing reports list their reasons`() {
        val failedCheck = """{"name":"The match progress is unchanged","passed":false,"detail":"before a, after b"}"""

        assertEquals(
            listOf("The report belongs to run old, not run", "The report is for the create phase, not check", "The match progress is unchanged: before a, after b"),
            upgradeReportFailures(report(runId = "old", phase = "create", passed = false, checks = failedCheck), runId = "run", phase = "check"),
        )
        assertEquals(listOf("The check phase did not finish"), upgradeReportFailures(report(runId = "run", phase = "check", passed = false), runId = "run", phase = "check"))
        assertEquals(1, upgradeReportFailures("not json", runId = "run", phase = "check").size)
    }

    /**
     * 建立一份報告的文字，含判定用不到的欄位。
     *
     * @param runId 本輪識別碼。
     * @param phase 段落。
     * @param passed 是否通過。
     * @param checks 檢查的 JSON。
     * @return 報告的文字。
     */
    private fun report(runId: String, phase: String, passed: Boolean, checks: String = """{"name":"ok","passed":true,"detail":null}""") =
        """{"runId":"$runId","phase":"$phase","target":"minecraft_v1.21.1_fabric","passed":$passed,"checks":[$checks],"world":null}"""
}
