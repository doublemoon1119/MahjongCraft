package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.getContextualDescriptor
import kotlinx.serialization.descriptors.getPolymorphicDescriptors
import kotlinx.serialization.descriptors.nonNullOriginal
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.modules.SerializersModule

/**
 * 把序列化描述走訪成文字：每個走得到的型別以序列化名稱各列一次。
 *
 * - 類別列出每個欄位的名稱、型別、是否可為 null 與是否可省略，以及會影響讀寫的註記。
 * - 列舉依宣告順序列出名稱。
 * - 封閉與開放多型列出子型別，開放多型的子型別來自 [module]。
 * - 同一個序列化名稱有不同內容時（例如泛型類別套上不同的型別參數）每種內容都列出。
 *
 * @property module 解析開放多型與 contextual 型別用的序列化模組。
 */
@OptIn(ExperimentalSerializationApi::class)
internal class SerialDescriptorRenderer(private val module: SerializersModule) {
    /** 以序列化名稱索引的已列型別內容，同名而內容不同時各存一份。 */
    private val entries = mutableMapOf<String, MutableSet<List<String>>>()

    /**
     * 從 [descriptor] 開始走訪。
     *
     * @param descriptor 格式的起點。
     */
    fun add(descriptor: SerialDescriptor) {
        visit(descriptor)
    }

    /**
     * 寫出所有已列型別。
     *
     * @return 依序列化名稱排序的內容。
     */
    fun lines(): List<String> = entries.entries
        .sortedBy { it.key }
        .flatMap { (_, variants) -> variants.sortedBy { it.joinToString(separator = "\n") }.flatten() }

    /**
     * 列出一個型別並走訪它用到的型別。
     *
     * @param descriptor 要列出的描述。
     */
    private fun visit(descriptor: SerialDescriptor) {
        val original = if (descriptor.isNullable) descriptor.nonNullOriginal else descriptor
        when (original.kind) {
            StructureKind.LIST, StructureKind.MAP -> original.elementDescriptors.forEach(::visit)
            is PrimitiveKind -> if (!original.serialName.startsWith(KOTLIN_PREFIX)) record(original.serialName, listOf(header(original)))
            SerialKind.CONTEXTUAL -> visitContextual(original)
            else -> visitNamed(original)
        }
    }

    /**
     * 列出 contextual 型別與它在 [module] 中的實際型別。
     *
     * @param descriptor contextual 描述。
     */
    private fun visitContextual(descriptor: SerialDescriptor) {
        val actual = module.getContextualDescriptor(descriptor)
        val added = record(descriptor.serialName, listOf(header(descriptor), "  -> ${actual?.let(::typeName) ?: "<unregistered>"}"))
        if (added) actual?.let(::visit)
    }

    /**
     * 列出類別、物件、列舉或多型型別，第一次列出時再走訪它的欄位與子型別。
     *
     * @param descriptor 要列出的描述。
     */
    private fun visitNamed(descriptor: SerialDescriptor) {
        val children = when (descriptor.kind) {
            PolymorphicKind.SEALED -> descriptor.getElementDescriptor(1).elementDescriptors.toList()
            PolymorphicKind.OPEN -> module.getPolymorphicDescriptors(descriptor)
            SerialKind.ENUM -> emptyList()
            else -> descriptor.elementDescriptors.toList()
        }
        val body = when (descriptor.kind) {
            SerialKind.ENUM -> (0 until descriptor.elementsCount).map { "  ${descriptor.getElementName(it)}${annotations(descriptor, it)}" }
            is PolymorphicKind -> children.map { "  | ${it.serialName}" }.sorted()
            else -> (0 until descriptor.elementsCount).map { index -> element(descriptor, index) }
        }
        if (record(descriptor.serialName, listOf(header(descriptor)) + body)) children.forEach(::visit)
    }

    /**
     * 欄位的一行內容。
     *
     * @param descriptor 所屬類別。
     * @param index 欄位位置。
     * @return 名稱、型別、可省略標記與註記。
     */
    private fun element(descriptor: SerialDescriptor, index: Int): String {
        val optional = if (descriptor.isElementOptional(index)) " (optional)" else ""
        return "  ${descriptor.getElementName(index)}: ${typeName(descriptor.getElementDescriptor(index))}$optional${annotations(descriptor, index)}"
    }

    /**
     * 型別的標題行：種類、序列化名稱、inline 標記與類別註記。
     *
     * @param descriptor 要列出的描述。
     * @return 標題行。
     */
    private fun header(descriptor: SerialDescriptor): String {
        val inline = if (descriptor.isInline) " inline" else ""
        val classAnnotations = renderAnnotations(descriptor.annotations)
        return "${descriptor.kind}$inline ${descriptor.serialName}$classAnnotations"
    }

    /**
     * 欄位上會影響讀寫的註記。
     *
     * @param descriptor 所屬類別。
     * @param index 欄位位置。
     * @return 以空白開頭的註記文字，沒有時為空字串。
     */
    private fun annotations(descriptor: SerialDescriptor, index: Int): String = renderAnnotations(descriptor.getElementAnnotations(index))

    /**
     * 寫出會影響讀寫的註記，其餘註記不列。
     *
     * @param annotations 註記。
     * @return 以空白開頭的註記文字，沒有時為空字串。
     */
    private fun renderAnnotations(annotations: List<Annotation>): String = annotations.mapNotNull { annotation ->
        when (annotation) {
            is JsonNames -> "@JsonNames(${annotation.names.joinToString()})"
            is JsonClassDiscriminator -> "@JsonClassDiscriminator(${annotation.discriminator})"
            is EncodeDefault -> "@EncodeDefault(${annotation.mode})"
            else -> null
        }
    }.joinToString(separator = "") { " $it" }

    /**
     * 型別在欄位中的寫法，集合寫出元素型別。
     *
     * @param descriptor 欄位的描述。
     * @return 型別名稱，可為 null 時以 `?` 結尾。
     */
    private fun typeName(descriptor: SerialDescriptor): String {
        val original = if (descriptor.isNullable) descriptor.nonNullOriginal else descriptor
        val base = when (original.kind) {
            StructureKind.LIST -> "List<${typeName(original.getElementDescriptor(0))}>"
            StructureKind.MAP -> "Map<${typeName(original.getElementDescriptor(0))}, ${typeName(original.getElementDescriptor(1))}>"
            else -> original.serialName
        }
        return if (descriptor.isNullable) "$base?" else base
    }

    /**
     * 登記一個型別的內容。
     *
     * @param serialName 型別的序列化名稱。
     * @param lines 內容。
     * @return 這份內容是否第一次登記。已登記過的內容不再走訪，自我參照的結構因此會停下。
     */
    private fun record(serialName: String, lines: List<String>): Boolean = entries.getOrPut(serialName) { mutableSetOf() }.add(lines)

    private companion object {
        /** Kotlin 內建型別的序列化名稱字首，這些型別不另列。 */
        const val KOTLIN_PREFIX: String = "kotlin."
    }
}
