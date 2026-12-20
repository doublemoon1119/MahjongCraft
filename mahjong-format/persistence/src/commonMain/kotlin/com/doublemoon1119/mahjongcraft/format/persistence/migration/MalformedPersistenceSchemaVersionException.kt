package com.doublemoon1119.mahjongcraft.format.persistence.migration

/**
 * 保存資料的版本欄位不存在，或不是整數。
 *
 * @param formatName 出問題的格式名稱。
 * @property versionKey 版本欄位名稱。
 * @property rawValue 版本欄位原本的內容；欄位不存在時為 null。
 */
class MalformedPersistenceSchemaVersionException(
    formatName: String,
    val versionKey: String,
    val rawValue: String?,
) : PersistenceVersionException(
    formatName = formatName,
    message = if (rawValue == null) {
        "Version field $versionKey of $formatName is missing"
    } else {
        "Version field $versionKey of $formatName must be an integer, but was $rawValue"
    },
)
