package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongSavedData
import com.mojang.datafixers.DataFixer
import net.minecraft.core.RegistryAccess
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.NbtUtils
import java.io.InputStream
import java.nio.file.Path

/**
 * 建立讀寫指定世界的存檔資料管理器。
 *
 * - 本 mod 的資料不引用登記表內容，使用空的登記表。
 * - 本 mod 的存檔資料不指定資料修正類型。原版遇到這種資料會出錯，載入器（例如 Fabric API）則直接讀取、不做修正。
 * - [UnfixedSavedDataStorage] 比照載入器的處理，讓測試反映遊戲中的行為。
 *
 * @param worldDirectory 世界存檔目錄。
 * @param fixer 讀取舊資料時使用的資料修正器。
 * @return 存檔資料管理器。
 */
fun dimensionDataStorage(worldDirectory: Path, fixer: DataFixer): SavedDataStorage = UnfixedSavedDataStorage(worldDirectory.resolve("data"), fixer, RegistryAccess.EMPTY)

/** 立即寫出所有待保存的資料，寫完才返回。 */
fun SavedDataStorage.saveNow() = saveAndJoin()

/**
 * 把存檔資料以原版的檔案格式直接寫進指定檔案。
 *
 * @param file 要寫入的檔案。
 */
fun MahjongSavedData.saveToFile(file: Path) {
    val content = CompoundTag().apply { put("data", writeData(CompoundTag())) }
    NbtIo.writeCompressed(NbtUtils.addCurrentDataVersion(content), file)
}

/**
 * 讀取以 GZIP 壓縮的 NBT，大小不設上限。
 *
 * @param input 壓縮的 NBT 資料。
 * @return 讀到的 NBT。
 */
fun readCompressedNbt(input: InputStream): CompoundTag = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap())
