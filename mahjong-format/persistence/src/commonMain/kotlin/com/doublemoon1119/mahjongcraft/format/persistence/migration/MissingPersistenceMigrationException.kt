package com.doublemoon1119.mahjongcraft.format.persistence.migration

/**
 * 升級鏈在兩個相鄰版本之間缺少一步。
 *
 * @param formatName 出問題的格式名稱。
 * @property sourceVersion 缺少的那一步的來源版本。
 * @property targetVersion 缺少的那一步的目標版本。
 */
class MissingPersistenceMigrationException(
    formatName: String,
    val sourceVersion: Int,
    val targetVersion: Int,
) : PersistenceVersionException(
    formatName = formatName,
    message = "Missing migration of $formatName from version $sourceVersion to $targetVersion",
)
