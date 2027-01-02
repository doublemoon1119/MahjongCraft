package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import java.nio.file.Files
import java.nio.file.Path

/** 這個版本中管理世界保存資料的型別。共用的程式一律使用這個名稱。 */
typealias SavedDataStorage = net.minecraft.world.level.storage.SavedDataStorage

/** 保存整個世界共用資料的管理器。 */
val MinecraftServer.worldSavedData: SavedDataStorage get() = dataStorage

/**
 * 這個版本用來登記資料的識別碼，命名空間是 mod ID，路徑是去掉 mod ID 前綴的名稱。
 *
 * @param key 資料的固定名稱。
 * @return 資料的識別碼。
 */
internal fun savedDataId(key: String): Identifier = resourceId(MinecraftModMetadata.MOD_ID, key.removePrefix("${MinecraftModMetadata.MOD_ID}_"))

/**
 * 取得世界保存資料的檔案位置。
 *
 * @param key 資料的固定名稱。
 * @return 相對於世界存檔目錄、以 `/` 分隔的路徑。
 */
fun savedDataPath(key: String): String = savedDataId(key).let { "data/${it.namespace}/${it.path}.dat" }

/**
 * 準備讀取世界保存資料，並取得檔案位置。
 *
 * - Minecraft 1.21.1 以前把資料直接放在 `data` 資料夾，原版升級世界時不會搬動 mod 的檔案。
 * - 只有舊位置有檔案時，把它移到這個版本的位置。兩處都有檔案時以這個版本的為準，舊檔案留在原處。
 *
 * @param worldDirectory 世界存檔目錄。
 * @param key 資料的固定名稱。
 * @return 資料的檔案。檔案不一定存在。
 * @throws java.io.IOException 無法移動舊檔案時。
 */
fun prepareSavedDataFile(worldDirectory: Path, key: String): Path {
    val file = worldDirectory.resolve(savedDataPath(key))
    val previous = worldDirectory.resolve("data/$key.dat")
    if (Files.notExists(file) && !Files.notExists(previous)) {
        Files.createDirectories(file.parent)
        Files.move(previous, file)
    }
    return file
}
