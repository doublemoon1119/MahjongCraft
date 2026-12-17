package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [moduleDependencyViolations] 與 [isForeignInternalType] 的邊界規則測試。 */
class ModuleBoundaryVerificationTest {
    /** 核心模組的正式程式依賴內建規則時回報；只在測試依賴時不回報。 */
    @Test
    fun `reports core production dependencies on built-in rules only`() {
        val violations = moduleDependencyViolations(
            productionDependencies = mapOf(
                ":mahjong-logic" to setOf(":mahjong-rules:riichi:mahjong-rules-riichi"),
                ":mahjong-flow:mahjong-flow-server" to setOf(":mahjong-logic"),
                ":minecraft_v1.21.1_mod" to setOf(":mahjong-rules:riichi:mahjong-rules-riichi"),
            ),
            allDependencies = mapOf(":mahjong-flow:mahjong-flow-server" to setOf(":mahjong-rules:taiwan:mahjong-rules-taiwan")),
            testFixtureProjects = emptySet(),
        )

        assertEquals(
            listOf(":mahjong-logic: production code depends on the built-in rule module :mahjong-rules:riichi:mahjong-rules-riichi"),
            violations,
        )
    }

    /** 名稱相近但不是核心模組的專案（例如 `:mahjong-rules`）不套用核心的規則。 */
    @Test
    fun `matches core modules by whole path segments`() {
        val violations = moduleDependencyViolations(
            productionDependencies = mapOf(":mahjong-ai-extra" to setOf(":mahjong-rules:riichi:mahjong-rules-riichi")),
            allDependencies = emptyMap(),
            testFixtureProjects = emptySet(),
        )

        assertEquals(emptyList(), violations)
    }

    /** 通用測試輔助模組不論正式或測試設定都不能依賴內建規則。 */
    @Test
    fun `reports shared test fixtures that depend on built-in rules`() {
        val violations = moduleDependencyViolations(
            productionDependencies = emptyMap(),
            allDependencies = mapOf(":mahjong-flow:mahjong-flow-testing" to setOf(":mahjong-logic", ":mahjong-rules:taiwan:mahjong-rules-taiwan")),
            testFixtureProjects = setOf(":mahjong-flow:mahjong-flow-testing"),
        )

        assertEquals(
            listOf(":mahjong-flow:mahjong-flow-testing: a shared test fixture module depends on the built-in rule module :mahjong-rules:taiwan:mahjong-rules-taiwan"),
            violations,
        )
    }

    /** 正式程式依賴測試輔助模組時回報；測試輔助模組彼此依賴不算。 */
    @Test
    fun `reports production dependencies on test fixture modules`() {
        val fixtures = setOf(":mahjong-logic:mahjong-logic-testing", ":mahjong-rules:riichi:mahjong-rules-riichi-testing")
        val violations = moduleDependencyViolations(
            productionDependencies = mapOf(
                ":minecraft_v1.21.1_mod-debug" to setOf(":mahjong-logic:mahjong-logic-testing"),
                ":mahjong-rules:riichi:mahjong-rules-riichi-testing" to setOf(":mahjong-logic:mahjong-logic-testing"),
            ),
            allDependencies = emptyMap(),
            testFixtureProjects = fixtures,
        )

        assertEquals(listOf(":minecraft_v1.21.1_mod-debug: production code depends on the test fixture module :mahjong-logic:mahjong-logic-testing"), violations)
    }

    /** 其他模組的 `internal` 套件算違規；自己的 `internal` 套件、非 MahjongCraft 型別與一般套件不算。 */
    @Test
    fun `detects foreign internal packages`() {
        val own = setOf("com/doublemoon1119/mahjongcraft/flow/common/concurrent/internal")

        assertTrue(isForeignInternalType("com/doublemoon1119/mahjongcraft/logic/table/internal/Seats", own))
        assertFalse(isForeignInternalType("com/doublemoon1119/mahjongcraft/flow/common/concurrent/internal/Gate", own))
        assertFalse(isForeignInternalType("com/doublemoon1119/mahjongcraft/logic/table/TableState", own))
        assertFalse(isForeignInternalType("com/doublemoon1119/mahjongcraft/logic/internals/Value", own))
        assertFalse(isForeignInternalType("kotlin/internal/PlatformImplementations", own))
    }
}
