package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 牌譜附註中的整數。不是整數時為 null。 */
internal val JsonElement.noteInteger: Int?
    get() = (this as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

/**
 * 讀取作為欄位名稱的座位。
 *
 * @param key 欄位名稱。
 * @return 從 0 開始的座位。不是標準寫法的非負整數時為 null。
 */
internal fun noteSeatIndex(key: String): Int? = key.toIntOrNull()?.takeIf { it >= 0 && key == it.toString() }
