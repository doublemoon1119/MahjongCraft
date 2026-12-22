package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import org.gradle.api.GradleException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證發布計畫列出的 tag、Maven 內容與安裝檔。 */
class ReleasePlanTest {
    private val fabric = target("minecraft-v1-fabric", modules = listOf("platform/minecraft/api", "platform/minecraft/v1/mod"))
    private val forge = target("minecraft-v1-forge", modules = listOf("platform/minecraft/api", "platform/minecraft/v1/mod"))
    private val versions = mapOf("logic-version" to "0.4.0", "rules-version" to "0.4.0", "minecraft-mod-version" to "0.5.0-SNAPSHOT")
    private val logic = mapOf(":mahjong-logic:logic" to listOf("g:logic:0.4.0", "g:logic-jvm:0.4.0"))

    /** 開發中的版本與沒有發布內容的版本線都略過；只發布函式庫時不需要選擇平台 target。 */
    @Test
    fun `lists released libraries and skips the rest`() {
        val plan = releasePlan(versions, logic, listOf(fabric, forge), selectedTargets = listOf("core"))

        assertEquals(
            listOf(
                PlannedRelease(
                    id = "logic",
                    version = "0.4.0",
                    tag = "logic/v0.4.0",
                    directory = "mahjong-logic",
                    publications = listOf(
                        PlannedPublication("g:logic-jvm:0.4.0", ":mahjong-logic:logic", "core"),
                        PlannedPublication("g:logic:0.4.0", ":mahjong-logic:logic", "core"),
                    ),
                    distributions = emptyList(),
                ),
            ),
            plan.releases,
        )
        assertEquals(
            listOf(
                SkippedRelease("minecraft-mod", "0.5.0-SNAPSHOT", "version in development"),
                SkippedRelease("rules", "0.4.0", "publishes nothing"),
            ),
            plan.skipped,
        )
    }

    /** 一條發布線只有一個 tag；每個 target 各出一份安裝檔，共用的 API 只由一個 target 產生。 */
    @Test
    fun `plans one tag for all targets of a train`() {
        val plan = releasePlan(
            versions = mapOf("minecraft-mod-version" to "0.5.0"),
            publications = mapOf(":minecraft_api" to listOf("g:api:0.5.0"), ":minecraft_v1_mod" to listOf("g:v1-api:0.5.0")),
            targets = listOf(forge, fabric),
            selectedTargets = listOf(forge.id, fabric.id),
        )

        val release = plan.releases.single()
        assertEquals("minecraft-mod/v0.5.0", release.tag)
        assertEquals(listOf(fabric.id, fabric.id), release.publications.map(PlannedPublication::producer))
        assertEquals(listOf(fabric.id, forge.id), release.distributions.map(PlannedDistribution::target))
    }

    /** 要發布的發布線有 target 沒有選到時失敗，不會寫出漏掉內容的計畫。 */
    @Test
    fun `requires every target of a released train`() {
        val failure = assertFailsWith<GradleException> {
            releasePlan(mapOf("minecraft-mod-version" to "0.5.0"), emptyMap(), listOf(fabric, forge), selectedTargets = listOf(fabric.id))
        }

        assertEquals("The release plan for minecraft-mod needs every target with its modules; select these too: minecraft-v1-forge", failure.message)
    }

    /** 規則的平台模組使用規則的版本，但只有平台 target 能產生；沒有選到那個 target 時失敗，不會漏掉或指派給 core。 */
    @Test
    fun `assigns rule platform modules to a target that loads them`() {
        val target = target("minecraft-v1-fabric", modules = listOf("mahjong-rules/riichi/platform/minecraft/common"))
        val module = ":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-common"
        val released = mapOf("rules-version" to "0.4.0", "minecraft-mod-version" to "0.5.0-SNAPSHOT")

        val plan = releasePlan(released, mapOf(module to listOf("g:riichi:0.4.0")), listOf(target), listOf(target.id))
        val failure = assertFailsWith<GradleException> { releasePlan(released, emptyMap(), listOf(target), listOf("core")) }

        assertEquals(target.id, plan.releases.single().publications.single().producer)
        assertEquals(emptyList(), plan.releases.single().distributions)
        assertEquals("The release plan for rules needs every target with its modules; select these too: minecraft-v1-fabric", failure.message)
    }

    /** 兩個模組發布同一個名稱、名稱的版本與版本線不同、模組不屬於任何版本線，或發布線沒有版本時失敗。 */
    @Test
    fun `rejects inconsistent publications`() {
        fun failure(publications: Map<String, List<String>>, targets: List<PlatformTarget> = emptyList()) =
            assertFailsWith<GradleException> { releasePlan(mapOf("logic-version" to "0.4.0"), publications, targets, listOf("core")) }.message

        assertEquals(
            "g:logic:0.4.0 is published more than once: :mahjong-logic:a, :mahjong-logic:b",
            failure(mapOf(":mahjong-logic:b" to listOf("g:logic:0.4.0"), ":mahjong-logic:a" to listOf("g:logic:0.4.0"))),
        )
        assertEquals(
            ":mahjong-logic:a publishes g:logic:0.3.0, but logic is at 0.4.0",
            failure(mapOf(":mahjong-logic:a" to listOf("g:logic:0.3.0"))),
        )
        assertEquals(":other is published but belongs to no version line", failure(mapOf(":other" to listOf("g:other:0.4.0"))))
        assertEquals("gradle/libs.versions.toml has no minecraft-mod-version", failure(emptyMap(), listOf(fabric)))
    }

    /**
     * 建立 `minecraft-mod` 發布線的 target。
     *
     * @param id target ID。
     * @param modules 模組路徑。
     * @return 其餘欄位使用固定值的 target。
     */
    private fun target(id: String, modules: List<String>) = PlatformTarget(
        id = id,
        platform = "minecraft",
        releaseTrain = "minecraft-mod",
        javaToolchain = 17,
        javaRelease = 17,
        runtimeEnvironments = setOf("jvm"),
        modules = modules,
        attributes = mapOf("loader" to id.substringAfterLast('-')),
    )
}
