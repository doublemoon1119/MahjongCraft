package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import kotlin.test.Test
import kotlin.test.assertEquals

/** JVM 簽章檔的比對。 */
class JvmApiTest {
    /** 新增類別與可以不實作的成員，以及放寬限制，都不影響既有的程式。 */
    @Test
    fun `compatible additions pass`() {
        val current = BASELINE.replace("public final class a/Shape", "public class a/Shape")
            .replace("\tpublic abstract fun size ()I", "\tpublic fun size ()I\n\tpublic fun name ()Ljava/lang/String;") +
            "public final class a/New : a/Base {\n\tpublic fun <init> ()V\n}\n"

        assertEquals(emptyList(), jvmApiProblems(BASELINE, current, sealedTypes = setOf("a/Outer\$Case")))
    }

    /** 移除、改變與加上限制的宣告逐一列出。 */
    @Test
    fun `removed and restricted declarations are listed`() {
        val current = BASELINE.replace("public final class a/Shape : a/Base", "public final class a/Shape")
            .replace("\tpublic fun <init> (I)V\n", "")
            .replace("\tpublic fun area ()I", "\tpublic final fun area ()I")
            .replace("\tpublic fun open ()V", "\tprotected fun open ()V")
            .replace(Regex("public final class a/Gone \\{\n}\n"), "")

        assertEquals(
            listOf(
                "removed a/Gone",
                "a/Shape no longer extends a/Base",
                "removed a/Shape: fun <init> (I)V",
                "a/Shape: fun area ()I is now final",
                "a/Shape: fun open ()V is now protected",
            ),
            jvmApiProblems(BASELINE, current, sealedTypes = setOf("a/Outer\$Case")),
        )
    }

    /** 既有介面新增必須實作的成員與 enum 新增項目，只在要求檢查新增的內容時列出。 */
    @Test
    fun `additions that break implementations are listed on request`() {
        val current = BASELINE.replace("\tpublic abstract fun size ()I", "\tpublic abstract fun size ()I\n\tpublic abstract fun depth ()I")
            .replace("\tpublic static final field RED La/Color;", "\tpublic static final field BLUE La/Color;\n\tpublic static final field RED La/Color;")

        assertEquals(
            listOf("a/Color: added enum entry BLUE", "a/Sized: added abstract fun depth ()I"),
            jvmApiProblems(BASELINE, current, sealedTypes = setOf("a/Outer\$Case")),
        )
        assertEquals(emptyList(), jvmApiProblems(BASELINE, current, sealedTypes = null))
    }

    /** 可實作的型別新增上層型別、sealed 型別新增子型別時列出；sealed 型別本身可以新增必須實作的成員。 */
    @Test
    fun `new parents and new sealed cases are listed`() {
        val current = BASELINE.replace("interface class a/Sized {", "interface class a/Sized : a/Named {")
            .replace("\tpublic abstract fun id ()I", "\tpublic abstract fun id ()I\n\tpublic abstract fun name ()I") +
            "\npublic final class a/Two : a/Outer\$Case {\n}\n"
        val existing = BASELINE.replace("final class a/Gone {", "final class a/Gone : a/Outer\$Case {")

        assertEquals(
            listOf("a/Sized now also extends a/Named", "added a/Two to sealed a/Outer\$Case"),
            jvmApiProblems(BASELINE, current, sealedTypes = setOf("a/Outer\$Case")),
        )
        assertEquals(listOf("added a/Gone to sealed a/Outer\$Case"), jvmApiProblems(BASELINE, existing, sealedTypes = setOf("a/Outer\$Case")))
    }

    /** sealed 型別有可實作的子型別時，它新增必須實作的成員或上層型別也會影響別人的實作。 */
    @Test
    fun `an open case passes the requirements of its sealed parent on`() {
        val baseline = "$BASELINE\npublic abstract interface class a/Open : a/Outer\$Case {\n}\n"
        val current = baseline.replace("interface class a/Outer\$Case {", "interface class a/Outer\$Case : a/Named {")
            .replace("\tpublic abstract fun id ()I", "\tpublic abstract fun id ()I\n\tpublic abstract fun name ()I")

        assertEquals(
            listOf("a/Outer\$Case now also extends a/Named", "a/Outer\$Case: added abstract fun name ()I"),
            jvmApiProblems(baseline, current, sealedTypes = setOf("a/Outer\$Case")),
        )
    }

    private companion object {
        /** 舊版本的簽章檔。 */
        const val BASELINE = "public abstract interface class a/Sized {\n\tpublic abstract fun size ()I\n}\n\n" +
            "public final class a/Shape : a/Base {\n\tpublic fun <init> (I)V\n\tpublic fun area ()I\n\tpublic fun open ()V\n}\n\n" +
            "public final class a/Color : java/lang/Enum {\n\tpublic static final field RED La/Color;\n}\n\n" +
            "public abstract interface class a/Outer\$Case {\n\tpublic abstract fun id ()I\n}\n\n" +
            "public final class a/One : a/Outer\$Case {\n}\n\n" +
            "public final class a/Gone {\n}\n"
    }
}
