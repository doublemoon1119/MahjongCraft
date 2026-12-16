package com.doublemoon1119.mahjongcraft.buildlogic

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [platformApiOptInAllowed] 的同意範圍與 [isRuleTestFixturesDirectory] 的判斷測試。 */
class PlatformApiOptInTest {
    /** MahjongCraft 自己的模組，正式與測試編譯都同意。 */
    @Test
    fun `own modules opt in for every compilation`() {
        assertTrue(platformApiOptInAllowed(extensionSide = false, compilation = "compileKotlinJvm"))
        assertTrue(platformApiOptInAllowed(extensionSide = false, compilation = "compileKotlin"))
        assertTrue(platformApiOptInAllowed(extensionSide = false, compilation = "compileTestKotlinJvm"))
    }

    /** 扮演第三方的模組只有測試編譯同意，正式程式碼只能用擴充 API。 */
    @Test
    fun `extension side modules opt in only for tests`() {
        assertFalse(platformApiOptInAllowed(extensionSide = true, compilation = "compileKotlinJvm"))
        assertFalse(platformApiOptInAllowed(extensionSide = true, compilation = "compileKotlin"))
        assertTrue(platformApiOptInAllowed(extensionSide = true, compilation = "compileTestKotlinJvm"))
        assertTrue(platformApiOptInAllowed(extensionSide = true, compilation = "compileTestKotlin"))
    }

    /** 名稱只是含有 `Test` 的正式編譯不算測試，例如測試支援用的原始碼集。 */
    @Test
    fun `production compilations whose name contains Test do not opt in`() {
        assertFalse(platformApiOptInAllowed(extensionSide = true, compilation = "compileTestSupportKotlin"))
        assertFalse(platformApiOptInAllowed(extensionSide = true, compilation = "compileTestSupportKotlinJvm"))
    }

    /** 規則資料夾下一層的 `testing` 與 `mahjong-rules/testing` 是規則的測試輔助模組。 */
    @Test
    fun `rule test fixtures directory is the testing folder directly under a rule`() {
        val root = Path.of("repo")
        assertTrue(isRuleTestFixturesDirectory(root, root.resolve("mahjong-rules/riichi/testing")))
        assertTrue(isRuleTestFixturesDirectory(root, root.resolve("mahjong-rules/testing")))
        assertFalse(isRuleTestFixturesDirectory(root, root.resolve("mahjong-rules")))
        assertFalse(isRuleTestFixturesDirectory(root, root.resolve("mahjong-rules/riichi/rule")))
        assertFalse(isRuleTestFixturesDirectory(root, root.resolve("mahjong-rules/riichi/platform/minecraft/testing")))
        assertFalse(isRuleTestFixturesDirectory(root, root.resolve("testing/mahjong-logic")))
    }
}
