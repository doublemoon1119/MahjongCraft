package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.mojang.datafixers.DataFixer
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtIo
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.storage.DimensionDataStorage
import java.io.InputStream
import java.nio.file.Path

/**
 * 建立讀寫指定世界的存檔資料管理器。
 *
 * @param worldDirectory 世界存檔目錄。
 * @param fixer 讀取舊資料時使用的資料修正器。
 * @return 存檔資料管理器。
 */
fun dimensionDataStorage(worldDirectory: Path, fixer: DataFixer): DimensionDataStorage = DimensionDataStorage(worldDirectory.resolve("data").toFile(), fixer)

/** 立即寫出所有待保存的資料，寫完才返回。 */
fun SavedDataStorage.saveNow() = save()

/**
 * 把存檔資料直接寫進指定檔案。
 *
 * @param file 要寫入的檔案。
 */
fun SavedData.saveToFile(file: Path) {
    save(file.toFile())
}

/**
 * 讀取以 GZIP 壓縮的 NBT，大小不設上限。
 *
 * @param input 壓縮的 NBT 資料。
 * @return 讀到的 NBT。
 */
fun readCompressedNbt(input: InputStream): CompoundTag = NbtIo.readCompressed(input)
