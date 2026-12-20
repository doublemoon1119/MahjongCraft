package com.doublemoon1119.mahjongcraft.format.persistence.migration

/**
 * 保存資料的版本無法升級到目前版本。
 *
 * @property formatName 出問題的格式名稱。
 * @param message 錯誤訊息。
 */
sealed class PersistenceVersionException(
    val formatName: String,
    message: String,
) : IllegalStateException(message)
