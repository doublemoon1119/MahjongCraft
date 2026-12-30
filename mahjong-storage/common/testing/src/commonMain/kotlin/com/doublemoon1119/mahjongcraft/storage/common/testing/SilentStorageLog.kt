package com.doublemoon1119.mahjongcraft.storage.common.testing

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLogLevel

/** 不留下任何記錄。 */
object SilentStorageLog : StorageLog {
    override fun isEnabled(source: String, level: StorageLogLevel): Boolean = false

    override fun log(source: String, level: StorageLogLevel, message: String, cause: Throwable?) = Unit
}
