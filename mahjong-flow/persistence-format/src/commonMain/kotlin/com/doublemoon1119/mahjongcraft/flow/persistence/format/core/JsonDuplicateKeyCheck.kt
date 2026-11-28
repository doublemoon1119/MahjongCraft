package com.doublemoon1119.mahjongcraft.flow.persistence.format.core

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * 確認 JSON 文字裡沒有任何物件重複使用同一個鍵。
 *
 * JSON 解析會讓重複的鍵只留下最後一個值，存檔裡兩筆同鍵的資料會被悄悄合併成一筆。
 * 存檔一律由對應的 Map 或物件寫出，正常不會有重複的鍵；出現時表示存檔被改動過，必須拒絕而不是猜測。
 * 鍵以 JSON 字串的實際內容比較，跳脫寫法不同但內容相同的鍵也算重複。
 *
 * @param text 已能正確解析的 JSON 文字。
 * @throws IllegalArgumentException 有物件重複使用同一個鍵時。
 */
internal fun requireNoDuplicateJsonKeys(text: String) {
    // 每一層容器各一個框：物件記錄已出現的鍵，陣列為 null。
    val frames = ArrayDeque<MutableSet<String>?>()
    var expectsKey = false
    var index = 0
    while (index < text.length) {
        when (text[index]) {
            '{' -> {
                frames.addLast(mutableSetOf())
                expectsKey = true
            }
            '[' -> {
                frames.addLast(null)
                expectsKey = false
            }
            '}', ']' -> {
                frames.removeLastOrNull()
                expectsKey = false
            }
            ',' -> expectsKey = frames.lastOrNull() != null
            '"' -> {
                val end = stringEnd(text, index)
                if (expectsKey) {
                    val raw = text.substring(index, end + 1)
                    val key = if ('\\' in raw) Json.decodeFromString(String.serializer(), raw) else raw.substring(1, raw.length - 1)
                    require(checkNotNull(frames.last()).add(key)) { "Duplicate JSON object key: $key" }
                    expectsKey = false
                }
                index = end
            }
        }
        index++
    }
}

/**
 * 找出從 [start] 的引號開始的 JSON 字串在哪裡結束。
 *
 * @param text JSON 文字。
 * @param start 字串開頭引號的位置。
 * @return 字串結尾引號的位置。
 */
private fun stringEnd(text: String, start: Int): Int {
    var index = start + 1
    while (text[index] != '"') {
        if (text[index] == '\\') index++
        index++
    }
    return index
}
