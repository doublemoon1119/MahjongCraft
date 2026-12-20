package com.doublemoon1119.mahjongcraft.format.persistence.migration

/**
 * 保存資料記錄了無效的版本。
 *
 * @param formatName 出問題的格式名稱。
 * @property version 資料記錄的版本。
 */
class InvalidPersistenceSchemaVersionException(
    formatName: String,
    val version: Int,
) : PersistenceVersionException(
    formatName = formatName,
    message = "Version of $formatName must be positive, but was $version",
)
