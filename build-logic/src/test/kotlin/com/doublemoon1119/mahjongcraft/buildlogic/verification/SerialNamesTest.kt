package com.doublemoon1119.mahjongcraft.buildlogic.verification

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/** [missingSerialNames] 的檢查範圍與違規位置測試。 */
class SerialNamesTest {
    /** 沒有 `@SerialName` 的類別、物件與介面都回報；巢狀宣告各自檢查。 */
    @Test
    fun `reports serializable declarations without a serial name`() = withFixture { root ->
        val project = root.resolve("format")
        project.write(
            "src/commonMain/kotlin/Model.kt",
            """
            @Serializable
            @SerialName("action")
            sealed interface ActionDto {
                @Serializable data object Pass : ActionDto

                @Serializable @SerialName("draw") data object Draw : ActionDto
            }

            @Serializable
            data class Payload(val value: Int)

            @Serializable
            sealed interface Shape
            """.trimIndent() + "\n",
        )

        assertEquals(
            expected = listOf(
                "format/src/commonMain/kotlin/Model.kt:10 Payload",
                "format/src/commonMain/kotlin/Model.kt:13 Shape",
                "format/src/commonMain/kotlin/Model.kt:4 Pass",
            ),
            actual = missingSerialNames(root, listOf(project)),
        )
    }

    /** 常數名稱、帶參數的註解與 enum 型別都不列為違規。 */
    @Test
    fun `accepts constant names, annotation arguments and enums`() = withFixture { root ->
        val project = root.resolve("format")
        project.write(
            "src/commonMain/kotlin/Model.kt",
            """
            @Serializable
            @SerialName(Keys.TILE_FACES)
            data class TileFaces(val faces: List<Int>)

            @OptIn(ExperimentalSerializationApi::class)
            @Serializable
            @SerialName("opt_in")
            data class OptedIn(val value: Int)

            @Serializable
            enum class Scope { ROUND, MATCH }
            """.trimIndent() + "\n",
        )

        assertEquals(emptyList(), missingSerialNames(root, listOf(project)))
    }

    /** 註解與字串中的宣告不算；寫在註解之間的說明不會讓真正的宣告被略過；完整名稱與括號前的空白都能辨認。 */
    @Test
    fun `reads only code and accepts qualified annotations`() = withFixture { root ->
        val project = root.resolve("format")
        project.write(
            "src/commonMain/kotlin/Model.kt",
            """
            /** 例如 `@Serializable data class Example(val x: Int)`。 */
            val sample = "@Serializable data class InString(val x: Int)"

            @Serializable /* 說明 */
            data object Hidden

            @kotlinx.serialization.Serializable
            data class Qualified(val value: Int)

            @Serializable
            @SerialName ("spaced")
            data class Spaced(val value: Int)
            """.trimIndent() + "\n",
        )

        assertEquals(
            expected = listOf(
                "format/src/commonMain/kotlin/Model.kt:5 Hidden",
                "format/src/commonMain/kotlin/Model.kt:8 Qualified",
            ),
            actual = missingSerialNames(root, listOf(project)),
        )
    }

    /** 測試 source set 與沒有 `@Serializable` 的宣告不檢查。 */
    @Test
    fun `ignores test sources and plain declarations`() = withFixture { root ->
        val project = root.resolve("format")
        project.write("src/commonTest/kotlin/Fixture.kt", "@Serializable\ndata class Fixture(val value: Int)\n")
        project.write("src/commonMain/kotlin/Plain.kt", "@JvmInline\nvalue class Plain(val value: Int)\n")

        assertEquals(emptyList(), missingSerialNames(root, listOf(project)))
    }

    /**
     * 在 project 目錄下寫入原始碼檔案，必要時建立父目錄。
     *
     * @param path 相對於 project 目錄的檔案路徑。
     * @param text 檔案內容。
     */
    private fun File.write(path: String, text: String) {
        resolve(path).apply { parentFile.mkdirs() }.writeText(text)
    }

    /**
     * 建立並在測試完成後刪除暫存目錄。
     *
     * @param block 使用暫存目錄的測試動作。
     */
    private fun withFixture(block: (File) -> Unit) {
        createTempDirectory("mahjongcraft-serial-names-test").toFile().apply {
            try {
                block(this)
            } finally {
                deleteRecursively()
            }
        }
    }
}
