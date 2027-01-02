package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag

/** 所有欄位的名稱。 */
val CompoundTag.tagKeys: Set<String> get() = keySet()

/**
 * 是否有指定型別的欄位。
 *
 * @param key 欄位名稱。
 * @param type 欄位型別，使用 [net.minecraft.nbt.Tag] 的常數。
 * @return 欄位存在且型別相同時為 true。
 */
fun CompoundTag.hasTag(key: String, type: Byte): Boolean = get(key)?.id == type

/**
 * 讀取整數。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為 0。
 */
fun CompoundTag.readInt(key: String): Int = getIntOr(key, 0)

/**
 * 讀取長整數。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為 0。
 */
fun CompoundTag.readLong(key: String): Long = getLongOr(key, 0L)

/**
 * 讀取單精度小數。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為 0。
 */
fun CompoundTag.readFloat(key: String): Float = getFloatOr(key, 0f)

/**
 * 讀取雙精度小數。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為 0。
 */
fun CompoundTag.readDouble(key: String): Double = getDoubleOr(key, 0.0)

/**
 * 讀取是否成立。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為 false。
 */
fun CompoundTag.readBoolean(key: String): Boolean = getBooleanOr(key, false)

/**
 * 讀取文字。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為空字串。
 */
fun CompoundTag.readString(key: String): String = getStringOr(key, "")

/**
 * 讀取位元組內容。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為空陣列。
 */
fun CompoundTag.readByteArray(key: String): ByteArray = getByteArray(key).orElseGet { ByteArray(0) }

/**
 * 讀取巢狀欄位。
 *
 * @param key 欄位名稱。
 * @return 保存的內容。欄位不存在或型別不符時為空的內容。
 */
fun CompoundTag.readCompound(key: String): CompoundTag = getCompoundOrEmpty(key)

/**
 * 讀取清單。
 *
 * @param key 欄位名稱。
 * @param elementType 元素型別，使用 [net.minecraft.nbt.Tag] 的常數。
 * @return 保存的清單。欄位不存在或元素型別不符時為空清單。
 */
fun CompoundTag.readList(key: String, elementType: Byte): ListTag = getListOrEmpty(key).takeIf { it.holdsOnly(elementType) } ?: ListTag()

/**
 * 讀取清單中的巢狀欄位。
 *
 * @param index 元素的位置。
 * @return 元素的內容。元素不存在或型別不符時為空的內容。
 */
fun ListTag.compoundAt(index: Int): CompoundTag = getCompoundOrEmpty(index)

/**
 * 讀取清單中的文字。
 *
 * @param index 元素的位置。
 * @return 元素的文字。元素不存在或型別不符時為空字串。
 */
fun ListTag.stringAt(index: Int): String = getStringOr(index, "")

/**
 * 清單的元素是否都是指定的型別。空清單一律為 true。
 *
 * @param elementType 元素型別，使用 `Tag.TAG_*` 常數。
 * @return 沒有其他型別的元素時為 true。
 */
fun ListTag.holdsOnly(elementType: Byte): Boolean = all { it.id == elementType }
