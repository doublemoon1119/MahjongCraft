package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup

import java.io.ByteArrayInputStream
import java.io.DataInputStream

/**
 * 從編譯後的 class 檔讀出它提到的類別名稱，只讀常數池，不載入類別。
 *
 * - 名稱是 JVM 內部格式，例如 `com/example/Foo`。
 * - 涵蓋直接參照的類別，以及欄位、方法型別與泛型簽章中出現的類別。
 * - 結果可能多出字串常數中剛好長得像類別名稱的文字，呼叫端找不到對應的 class 檔時略過即可。
 */
internal object ClassFileReferences {
    /** class 檔開頭的識別碼。 */
    private const val MAGIC = 0xCAFEBABE.toInt()

    /** 型別描述與泛型簽章中的類別名稱，例如 `Lcom/example/Foo;` 或 `Lcom/example/Foo<`。 */
    private val DESCRIPTOR_NAME = Regex("L([A-Za-z0-9_$/]+)[;<]")

    /** 單獨出現的內部類別名稱，例如類別常數 `com/example/Foo`。 */
    private val INTERNAL_NAME = Regex("[A-Za-z0-9_$]+(/[A-Za-z0-9_$]+)+")

    /**
     * 讀出 [classFile] 提到的類別名稱。
     *
     * @param classFile class 檔的內容。
     * @return 提到的類別內部名稱。
     * @throws IllegalArgumentException 不是 class 檔，或常數池含有不認得的項目時拋出。
     */
    fun referencedClassNames(classFile: ByteArray): Set<String> {
        val input = DataInputStream(ByteArrayInputStream(classFile))
        require(input.readInt() == MAGIC) { "Not a class file" }
        input.skipBytes(VERSION_BYTES)
        val count = input.readUnsignedShort()
        val names = mutableSetOf<String>()
        var index = 1
        while (index < count) {
            val tag = input.readUnsignedByte()
            if (tag == TAG_UTF8) {
                collectNames(input.readUTF(), names)
            } else {
                input.skipBytes(entrySize(tag))
            }
            index += if (tag == TAG_LONG || tag == TAG_DOUBLE) 2 else 1
        }
        return names
    }

    /**
     * 把一段常數文字中的類別名稱加入 [names]。
     *
     * @param text 常數池的文字。
     * @param names 收集結果。
     */
    private fun collectNames(text: String, names: MutableSet<String>) {
        if (INTERNAL_NAME.matches(text)) names += text
        DESCRIPTOR_NAME.findAll(text).forEach { names += it.groupValues[1] }
    }

    /**
     * 文字以外的常數池項目佔用的位元組數。
     *
     * @param tag 項目的種類。
     * @return 位元組數。
     * @throws IllegalArgumentException 不認得的種類。
     */
    private fun entrySize(tag: Int): Int = when (tag) {
        TAG_CLASS, TAG_STRING, TAG_METHOD_TYPE, TAG_MODULE, TAG_PACKAGE -> 2
        TAG_METHOD_HANDLE -> 3
        TAG_INTEGER, TAG_FLOAT, TAG_FIELD_REF, TAG_METHOD_REF, TAG_INTERFACE_METHOD_REF, TAG_NAME_AND_TYPE, TAG_DYNAMIC, TAG_INVOKE_DYNAMIC -> 4
        TAG_LONG, TAG_DOUBLE -> 8
        else -> throw IllegalArgumentException("Unknown constant pool tag: $tag")
    }

    /** 次版本與主版本的位元組數。 */
    private const val VERSION_BYTES = 4
    private const val TAG_UTF8 = 1
    private const val TAG_INTEGER = 3
    private const val TAG_FLOAT = 4
    private const val TAG_LONG = 5
    private const val TAG_DOUBLE = 6
    private const val TAG_CLASS = 7
    private const val TAG_STRING = 8
    private const val TAG_FIELD_REF = 9
    private const val TAG_METHOD_REF = 10
    private const val TAG_INTERFACE_METHOD_REF = 11
    private const val TAG_NAME_AND_TYPE = 12
    private const val TAG_METHOD_HANDLE = 15
    private const val TAG_METHOD_TYPE = 16
    private const val TAG_DYNAMIC = 17
    private const val TAG_INVOKE_DYNAMIC = 18
    private const val TAG_MODULE = 19
    private const val TAG_PACKAGE = 20
}
