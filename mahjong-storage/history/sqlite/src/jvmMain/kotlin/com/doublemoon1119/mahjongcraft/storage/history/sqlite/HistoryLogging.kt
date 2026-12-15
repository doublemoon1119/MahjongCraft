package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass

/**
 * 建立牌譜儲存用的 logger，名稱為 `MahjongCraft/<類別名>`，例如 `MahjongCraft/SqliteHistoryStore`。
 *
 * 名稱格式與 MahjongCraft 其他記錄相同，可以用同一組名稱篩選記錄。
 *
 * @param owner 使用這個 logger 的類別。
 * @return 對應的 logger。
 */
internal fun historyLogger(owner: KClass<*>): Logger = LoggerFactory.getLogger(
    "MahjongCraft/${requireNotNull(owner.simpleName) { "Logger owner must be a named class" }}",
)
