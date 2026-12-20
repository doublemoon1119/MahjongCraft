package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

/**
 * 格式快照：把存檔或網路格式的結構寫成固定順序的文字。
 *
 * 同一份格式每次都寫出相同的文字，格式一變文字就跟著變，提交進 Git 後由測試比對。每一段以名稱排序，段內的內容由呼叫端
 * 或各段的寫法決定順序，不依賴執行環境。
 */
class FormatSnapshot {
    /** 以段落名稱索引的內容。 */
    private val sections = mutableMapOf<String, List<String>>()

    /**
     * 加入序列化格式的結構：從 [roots] 走到的每個型別各列一次。
     *
     * @param section 段落名稱。
     * @param roots 格式的起點，例如存檔封套或每個頻道的訊息型別。
     * @param module 解析開放多型與 contextual 型別用的序列化模組。
     */
    fun serialRoots(section: String, roots: Collection<SerialDescriptor>, module: SerializersModule = EmptySerializersModule()) {
        val renderer = SerialDescriptorRenderer(module)
        roots.forEach(renderer::add)
        put(section, listOf("roots: " + roots.map { it.serialName }.sorted().joinToString()) + renderer.lines())
    }

    /**
     * 加入 JSON 設定。設定一變，寫出的資料就跟著變。
     *
     * @param section 段落名稱。
     * @param json 要記錄的 JSON 設定。
     */
    fun json(section: String, json: Json) {
        put(section, JsonConfigurationRenderer.lines(json.configuration))
    }

    /**
     * 加入對照表，例如 type key 對 DTO 或頻道對訊息型別。
     *
     * @param section 段落名稱。
     * @param rows 每一列的鍵與值，依鍵排序。
     */
    fun table(section: String, rows: Map<String, String>) {
        put(section, rows.entries.sortedBy { it.key }.map { (key, value) -> "$key -> $value" })
    }

    /**
     * 加入呼叫端已排好順序的內容，例如資料表欄位或 NBT 欄位。
     *
     * @param section 段落名稱。
     * @param lines 內容，呼叫端負責固定順序。
     */
    fun lines(section: String, lines: List<String>) {
        put(section, lines)
    }

    /**
     * 寫出完整快照。
     *
     * @return 以段落名稱排序的文字，以換行結尾。
     */
    fun render(): String = sections.entries
        .sortedBy { it.key }
        .joinToString(separator = "\n") { (name, lines) -> (listOf("## $name") + lines).joinToString(separator = "\n", postfix = "\n") }

    /**
     * 登記一段內容。
     *
     * @param section 段落名稱，不可重複。
     * @param lines 內容。
     * @throws IllegalArgumentException 段落名稱重複時拋出。
     */
    private fun put(section: String, lines: List<String>) {
        require(section !in sections) { "Format snapshot section is added twice: $section" }
        sections[section] = lines
    }
}
