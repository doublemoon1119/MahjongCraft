package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.test.Test
import kotlin.test.assertEquals

/** [cyclicPackageEdges]、[featurePackage] 與 [packageEdge] 的測試。 */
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

    /** 只算有 class 檔的套件：檢查前移除的產生程式碼套件即使與上層套件互相引用，也不算循環。 */
    @Test
    fun `packages without class files are not counted`() {
        val classes = mapOf(
            "a/db/Database.class" to listOf("a/db/generated/DatabaseImpl"),
            "a/store/Store.class" to listOf("a/db/Database"),
        )

        val dependencies = ownPackageDependencies(classes)

        assertEquals(mapOf("a/store" to setOf("a/db")), dependencies)
        assertEquals(emptySet(), cyclicPackageEdges(dependencies))
    }

    /** 列為產生程式碼的套件不計入，它造成的循環消失；它底下手寫的子套件照常計算，循環照常回報。 */
    @Test
    fun `generated packages are skipped by exact name only`() {
        val classes = mapOf(
            "a/db/Database.class" to listOf("a/db/generated/DatabaseImpl", "a/db/generated/nested/Helper"),
            "a/db/generated/DatabaseImpl.class" to listOf("a/db/Database"),
            "a/db/generated/nested/Helper.class" to listOf("a/db/Database"),
        )

        val withoutGenerated = ownPackageDependencies(classes, generatedPackages = setOf("a/db/generated"))

        assertEquals(
            setOf("a/db" to "a/db/generated/nested", "a/db/generated/nested" to "a/db"),
            cyclicPackageEdges(withoutGenerated),
        )
        assertEquals(
            setOf(
                "a/db" to "a/db/generated",
                "a/db" to "a/db/generated/nested",
                "a/db/generated" to "a/db",
                "a/db/generated/nested" to "a/db",
            ),
            cyclicPackageEdges(ownPackageDependencies(classes)),
        )
    }
}
