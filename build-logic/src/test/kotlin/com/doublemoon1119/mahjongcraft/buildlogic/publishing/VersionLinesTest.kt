package com.doublemoon1119.mahjongcraft.buildlogic.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證原始碼檔案屬於哪條版本線。 */
class VersionLinesTest {
    /** 核心、規則與平台模組各自使用所屬的版本。平台模組共用的原始碼資料夾沒有列在 target 中，使用平台的版本。 */
    @Test
    fun `sources use the version of their module or shared folder`() {
        val targets = listOf(target("minecraft", "minecraft-mod", listOf("platform/minecraft/common", "mahjong-rules/riichi/platform/minecraft/common")))
        fun alias(path: String) = versionAliasOfSource("$path/src/main/kotlin/A.kt", targets)

        assertEquals("logic-version", alias("mahjong-logic/logic"))
        assertEquals("rules-version", alias("mahjong-rules/riichi/rule"))
        assertEquals("rules-version", alias("mahjong-rules/riichi/platform/minecraft/common"))
        assertEquals("minecraft-mod-version", alias("platform/minecraft/common"))
        assertEquals("minecraft-mod-version", alias("platform/minecraft/forge-neoforge"))
        assertNull(alias("platform/other/common"))
    }

    /** 同一個平台資料夾有兩條版本線時，共用的原始碼資料夾無法判斷，不會任選一條。 */
    @Test
    fun `a shared folder of two version lines is ambiguous`() {
        val targets = listOf(
            target("minecraft", "minecraft-mod", listOf("platform/minecraft/mod")),
            target("minecraft", "minecraft-proxy", listOf("platform/minecraft/proxy")),
        )

        assertEquals("minecraft-proxy-version", versionAliasOfSource("platform/minecraft/proxy/src/main/kotlin/A.kt", targets))
        assertNull(versionAliasOfSource("platform/minecraft/shared/src/main/kotlin/A.kt", targets))
    }

    /**
     * 建立 target。
     *
     * @param platform 平台名稱。
     * @param releaseTrain 發布線 ID。
     * @param modules 模組路徑。
     * @return 其餘欄位使用固定值的 target。
     */
    private fun target(platform: String, releaseTrain: String, modules: List<String>) = PlatformTarget(
        id = releaseTrain,
        platform = platform,
        releaseTrain = releaseTrain,
        javaToolchain = 17,
        javaRelease = 17,
        runtimeEnvironments = setOf("jvm"),
        modules = modules,
        attributes = emptyMap(),
    )
}
