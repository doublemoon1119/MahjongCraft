package com.doublemoon1119.mahjongcraft.flow.common.observer.service

import kotlin.uuid.Uuid

/**
 * 一條客戶端連線。
 *
 * 由平台層提供。同一條連線在存活期間一律是同一個物件，換線或重新登入後是另一個物件；比較時只看物件身分。
 */
interface ObserverConnection {
    /** 這條連線的玩家。 */
    val observerId: Uuid
}
