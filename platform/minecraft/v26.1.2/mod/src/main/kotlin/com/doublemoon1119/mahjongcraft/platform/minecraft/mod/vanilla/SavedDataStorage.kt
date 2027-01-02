package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.saveddata.SavedDataType

/**
 * 取得存在世界中的資料。
 *
 * - 管理器已經載入過就直接回傳，否則讀取檔案，檔案不存在時建立新的資料。
 * - 資料不經過原版的資料修正，Fabric 與 NeoForge 都接受不指定修正類型。
 *
 * @param S 資料型別。
 * @param key 資料的固定名稱。
 * @param decode 從讀到的內容還原資料。
 * @param create 沒有檔案時建立新的資料。
 * @return 管理器持有的資料。
 */
fun <S : SavedData> SavedDataStorage.computeSavedData(key: String, decode: (CompoundTag) -> S, create: () -> S): S = computeIfAbsent(savedDataType(key, decode, create))

/**
 * 以 [data] 取代管理器中的資料，下次存檔時寫出。
 *
 * @param key 資料的固定名稱。
 * @param data 新的資料。
 */
fun <S : SavedData> SavedDataStorage.replaceSavedData(key: String, data: S) = set(
    savedDataType<S>(key = key, decode = { error("Replaced saved data is not read again: $key") }, create = { data }),
    data,
)

/**
 * 建立管理器辨識與讀寫資料用的型別。管理器只以識別碼區分，所以同一個名稱每次建立的結果視為相同。
 *
 * @param key 資料的固定名稱。
 * @param decode 從讀到的內容還原資料。
 * @param create 沒有檔案時建立新的資料。
 * @return 資料的型別。
 */
private fun <S : SavedData> savedDataType(key: String, decode: (CompoundTag) -> S, create: () -> S): SavedDataType<S> = UnfixedSavedDataTypes.create(
    savedDataId(key),
    create,
    CompoundTag.CODEC.xmap(decode) { (it as TagSavedData).writeData(CompoundTag()) },
)
