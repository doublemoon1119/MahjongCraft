package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

import kotlin.uuid.Uuid

/**
 * 判斷 [value] 是否為標準寫法的 UUID 字串。
 *
 * @param value 欲檢查的字串。
 * @return 可以解析成 UUID，且與解析結果的標準寫法完全相同時為 true。
 */
fun isCanonicalUuid(value: String): Boolean = parseCanonicalUuidOrNull(value) != null

/**
 * 把 MahjongCraft 自己寫出的 UUID 字串解析成 UUID，只接受標準寫法，例如存檔與伺服器和用戶端之間的封包。
 *
 * 只差大小寫或連字號的兩個字串會解析成同一個 UUID：當作鍵時後讀的一筆會悄悄蓋掉前一筆，當作集合元素時會合併。
 * 這些資料一律以標準寫法寫出，因此其他寫法代表內容損壞。玩家手動輸入的文字不適用，例如牌譜篩選中輸入的對局 ID。
 *
 * @param value UUID 字串。
 * @return 解析後的 UUID。
 * @throws IllegalArgumentException [value] 不是 UUID，或不是標準寫法時。
 */
fun parseCanonicalUuid(value: String): Uuid {
    val uuid = Uuid.parse(value)
    require(uuid.toString() == value) { "UUID must use the canonical form: $value" }
    return uuid
}

/**
 * 同 [parseCanonicalUuid]，但不是 UUID 或不是標準寫法時回傳 null。
 *
 * @param value UUID 字串。
 * @return 解析後的 UUID。不是標準寫法的 UUID 時為 null。
 */
fun parseCanonicalUuidOrNull(value: String): Uuid? = Uuid.parseOrNull(value)?.takeIf { it.toString() == value }
