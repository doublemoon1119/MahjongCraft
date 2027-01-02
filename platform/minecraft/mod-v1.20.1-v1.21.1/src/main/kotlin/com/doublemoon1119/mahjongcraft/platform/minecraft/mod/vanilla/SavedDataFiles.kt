package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.world.level.storage.DimensionDataStorage

/** 這些版本中管理世界保存資料的型別。共用的程式一律使用這個名稱。 */
typealias SavedDataStorage = DimensionDataStorage

/**
 * 取得世界保存資料的檔案位置。
 *
 * @param key 資料的固定名稱。
 * @return 相對於世界存檔目錄、以 `/` 分隔的路徑。
 */
fun savedDataPath(key: String): String = "data/$key.dat"
