package com.doublemoon1119.mahjongcraft.flow.persistence.format.core

import kotlin.uuid.Uuid

/**
 * 判斷 [value] 是否為標準寫法的 UUID 字串。
 *
 * 以 UUID 字串為鍵的存檔索引都要求標準寫法：只差大小寫或連字號的兩個鍵會解析成同一個 UUID，還原時會被合併成一筆。
 *
 * @param value 欲檢查的字串。
 * @return 可以解析成 UUID，且與解析結果的標準寫法完全相同時為 true。
 */
internal fun isCanonicalUuid(value: String): Boolean = runCatching { Uuid.parse(value).toString() == value }.getOrDefault(false)
