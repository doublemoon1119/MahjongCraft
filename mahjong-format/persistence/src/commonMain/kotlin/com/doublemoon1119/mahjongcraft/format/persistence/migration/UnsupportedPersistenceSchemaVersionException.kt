package com.doublemoon1119.mahjongcraft.format.persistence.migration

/**
 * 保存資料的版本比目前程式支援的版本新，通常是較新的 MahjongCraft 寫出的。
 *
 * @param formatName 出問題的格式名稱。
 * @property version 資料記錄的版本。
 * @property currentVersion 目前程式支援的版本。
 */
class UnsupportedPersistenceSchemaVersionException(
    formatName: String,
    val version: Int,
    val currentVersion: Int,
) : PersistenceVersionException(
    formatName = formatName,
    message = "Version $version of $formatName is newer than supported version $currentVersion",
)
