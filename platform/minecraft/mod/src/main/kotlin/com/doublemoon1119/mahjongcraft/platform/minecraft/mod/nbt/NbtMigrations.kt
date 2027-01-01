package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt

import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import net.minecraft.nbt.CompoundTag

/**
 * 升級一份在 [versionKey] 記錄自身版本的 NBT，不改動傳入的內容。升級後把版本欄位改成目前版本。
 *
 * @param nbt 世界讀出的 NBT。
 * @param versionKey 記錄版本的整數欄位名稱，呼叫前須已確認存在。
 * @return 目前版本的 NBT 複本。
 * @throws PersistenceVersionException 版本無效、較新或升級鏈不完整時。
 */
internal fun ConsecutiveMigrations<CompoundTag>.migrateNbt(nbt: CompoundTag, versionKey: String): CompoundTag {
    val version = nbt.readInt(versionKey)
    preflight(version)
    if (version == currentVersion) return nbt
    return migrate(version, nbt.copy()).apply { putInt(versionKey, currentVersion) }
}
