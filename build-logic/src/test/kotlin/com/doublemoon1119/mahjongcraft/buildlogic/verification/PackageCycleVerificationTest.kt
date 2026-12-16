package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.test.Test
import kotlin.test.assertEquals

/** [cyclicPackageEdges]、[featurePackage] 與 [baselineEdges] 的測試。 */
class PackageCycleVerificationTest {
    /** 只有落在循環中的相依會回報；單向相依不回報。 */
    @Test
    fun `reports only dependencies inside a cycle`() {
        val edges = cyclicPackageEdges(
            mapOf(
                "a" to setOf("b", "x"),
                "b" to setOf("c"),
                "c" to setOf("a"),
                "x" to setOf("y"),
            ),
        )

        assertEquals(setOf("a" to "b", "b" to "c", "c" to "a"), edges)
    }

    /** 父套件與子套件互相使用也算循環。 */
    @Test
    fun `reports a parent and child package that use each other`() {
        val edges = cyclicPackageEdges(mapOf("event" to setOf("event/opening"), "event/opening" to setOf("event")))

        assertEquals(setOf("event" to "event/opening", "event/opening" to "event"), edges)
    }

    /** 沒有循環時不回報。 */
    @Test
    fun `reports nothing for a layered graph`() {
        assertEquals(emptySet(), cyclicPackageEdges(mapOf("top" to setOf("middle", "bottom"), "middle" to setOf("bottom"))))
    }

    /** 暫時清單只取該專案的行，略過空行與註解。 */
    @Test
    fun `reads the baseline lines of one project`() {
        val baseline = """
            # comment
            :a com.x.p -> com.x.q

            :b com.x.r -> com.x.s
            :a com.x.q -> com.x.p
        """.trimIndent()

        assertEquals(setOf("com.x.p -> com.x.q", "com.x.q -> com.x.p"), baselineEdges(baseline, ":a"))
    }

    /** 相依以點分隔的套件名稱表示。 */
    @Test
    fun `formats edges with dotted package names`() {
        assertEquals("com.x.a -> com.x.b", packageEdge("com/x/a", "com/x/b"))
    }

    /** `internal` 與 `platform` 子套件併回上層套件；其他子套件與只有一層的名稱不變。 */
    @Test
    fun `merges access tier packages into their feature package`() {
        assertEquals("com/x/table", featurePackage("com/x/table/internal"))
        assertEquals("com/x/table", featurePackage("com/x/table/platform"))
        assertEquals("com/x/table/layout", featurePackage("com/x/table/layout"))
        assertEquals("internal", featurePackage("internal"))
    }
}
