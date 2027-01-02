package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.storage.DimensionDataStorage
import java.nio.file.Path

/** 這些版本中管理世界保存資料的型別。共用的程式一律使用這個名稱。 */
typealias SavedDataStorage = DimensionDataStorage

/** 保存整個世界共用資料的管理器。 */
val MinecraftServer.worldSavedData: SavedDataStorage get() = overworld().dataStorage

/**
 * 取得世界保存資料的檔案位置。
 *
 * @param key 資料的固定名稱。
 * @return 相對於世界存檔目錄、以 `/` 分隔的路徑。
 */
fun savedDataPath(key: String): String = "data/$key.dat"

/**
 * 準備讀取世界保存資料，並取得檔案位置。
 *
 * @param worldDirectory 世界存檔目錄。
 * @param key 資料的固定名稱。
 * @return 資料的檔案。檔案不一定存在。
 */
fun prepareSavedDataFile(worldDirectory: Path, key: String): Path = worldDirectory.resolve(savedDataPath(key))

/**
 * 以 [data] 取代管理器中的資料，下次存檔時寫出。
 *
 * @param key 資料的固定名稱。
 * @param data 新的資料。
 */
fun SavedDataStorage.replaceSavedData(key: String, data: SavedData) = set(key, data)
