package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import kotlinx.serialization.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證格式快照的寫法：固定順序、走到每個用到的型別，並記下會影響讀寫的資訊。 */
@OptIn(ExperimentalSerializationApi::class)
class FormatSnapshotTest {
    /** 類別、列舉、集合、封閉與開放多型、自訂基本型別與註記都會列出，自我參照不會重複走訪。 */
    @Test
    fun `the snapshot lists every reachable type once`() {
        val module = SerializersModule {
            polymorphic(Shape::class) {
                subclass(Circle::class)
                subclass(Square::class)
            }
        }
        val snapshot = FormatSnapshot()
        snapshot.serialRoots(section = "sample", roots = listOf(serializer<Root>().descriptor), module = module)

        assertEquals(
            expected = """
                ## sample
                roots: sample.Root
                CLASS sample.Circle
                  radius: kotlin.Int
                CLASS sample.Node
                  next: sample.Node?
                CLASS sample.Root
                  name: kotlin.String @JsonNames(title)
                  colour: sample.Colour (optional)
                  tags: List<sample.Tag>
                  scores: Map<kotlin.String, kotlin.Int?>
                  shape: kotlinx.serialization.Polymorphic<Shape>
                  move: sample.Move
                  node: sample.Node?
                CLASS sample.Square
                  side: kotlin.Int
                ENUM sample.Colour
                  RED
                  BLUE
                OPEN kotlinx.serialization.Polymorphic<Shape>
                  | sample.Circle
                  | sample.Square
                SEALED sample.Move @JsonClassDiscriminator(kind)
                  | sample.Move.Discard
                  | sample.Move.Pass
                OBJECT sample.Move.Pass @JsonClassDiscriminator(kind)
                CLASS sample.Move.Discard @JsonClassDiscriminator(kind)
                  tile: sample.Tag
                STRING sample.Tag

            """.trimIndent().sortedEntries(),
            actual = snapshot.render().sortedEntries(),
        )
    }

    /** 段落依名稱排序，JSON 設定逐項列出。 */
    @Test
    fun `sections are sorted and JSON settings are listed`() {
        val snapshot = FormatSnapshot()
        snapshot.table(section = "b", rows = mapOf("y" to "2", "x" to "1"))
        snapshot.json(section = "a", json = Json { encodeDefaults = true })

        val rendered = snapshot.render()

        assertEquals(expected = 0, actual = rendered.indexOf("## a"))
        assertEquals(expected = true, actual = "encodeDefaults = true" in rendered)
        assertEquals(expected = true, actual = rendered.endsWith("## b\nx -> 1\ny -> 2\n"))
    }

    /** 泛型類別套上不同的型別參數時，同一個序列化名稱的每種內容都列出。 */
    @Test
    fun `a generic class lists each of its shapes`() {
        val snapshot = FormatSnapshot()
        snapshot.serialRoots(section = "generic", roots = listOf(serializer<Holder>().descriptor))

        assertEquals(
            expected = """
                ## generic
                roots: sample.Holder
                CLASS sample.Box
                  value: kotlin.Int
                CLASS sample.Box
                  value: kotlin.String
                CLASS sample.Holder
                  numbers: sample.Box
                  words: sample.Box

            """.trimIndent(),
            actual = snapshot.render(),
        )
    }

    /** 同一個段落名稱不能加兩次。 */
    @Test
    fun `a section cannot be added twice`() {
        val snapshot = FormatSnapshot()
        snapshot.lines(section = "a", lines = emptyList())

        assertFailsWith<IllegalArgumentException> { snapshot.lines(section = "a", lines = emptyList()) }
    }

    /**
     * 把快照拆成各型別區塊後排序，讓比對不受同名排序細節影響。
     *
     * @return 排序後的區塊。
     */
    private fun String.sortedEntries(): List<String> = trimEnd().split(Regex("\n(?=\\S)")).sorted()

    /** 範例根型別。 */
    @Serializable
    @SerialName("sample.Root")
    private data class Root(
        @JsonNames("title") val name: String,
        val colour: Colour = Colour.RED,
        val tags: List<Tag>,
        val scores: Map<String, Int?>,
        val shape: Shape,
        val move: Move,
        val node: Node?,
    )

    /** 範例列舉。 */
    @Serializable
    @SerialName("sample.Colour")
    private enum class Colour { RED, BLUE }

    /**
     * 以自訂序列化器寫成字串的範例型別。
     *
     * @property value 內容。
     */
    @Serializable(with = TagSerializer::class)
    private data class Tag(val value: String)

    /** [Tag] 的序列化器。 */
    private object TagSerializer : KSerializer<Tag> {
        override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("sample.Tag", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: Tag) = encoder.encodeString(value.value)

        override fun deserialize(decoder: Decoder): Tag = Tag(decoder.decodeString())
    }

    /** 範例開放多型。 */
    @Polymorphic
    private interface Shape

    /**
     * 範例子型別。
     *
     * @property radius 半徑。
     */
    @Serializable
    @SerialName("sample.Circle")
    private data class Circle(val radius: Int) : Shape

    /**
     * 範例子型別。
     *
     * @property side 邊長。
     */
    @Serializable
    @SerialName("sample.Square")
    private data class Square(val side: Int) : Shape

    /** 範例封閉多型。 */
    @Serializable
    @SerialName("sample.Move")
    @JsonClassDiscriminator("kind")
    private sealed interface Move {
        /** 範例物件。 */
        @Serializable
        @SerialName("sample.Move.Pass")
        data object Pass : Move

        /**
         * 範例子型別。
         *
         * @property tile 打出的牌。
         */
        @Serializable
        @SerialName("sample.Move.Discard")
        data class Discard(val tile: Tag) : Move
    }

    /**
     * 自我參照的範例型別。
     *
     * @property next 下一個節點。
     */
    @Serializable
    @SerialName("sample.Node")
    private data class Node(val next: Node?)

    /**
     * 範例泛型類別。
     *
     * @param T 內容的型別。
     * @property value 內容。
     */
    @Serializable
    @SerialName("sample.Box")
    private data class Box<T>(val value: T)

    /**
     * 用兩種型別參數的範例類別。
     *
     * @property numbers 數字。
     * @property words 文字。
     */
    @Serializable
    @SerialName("sample.Holder")
    private data class Holder(val numbers: Box<Int>, val words: Box<String>)
}
