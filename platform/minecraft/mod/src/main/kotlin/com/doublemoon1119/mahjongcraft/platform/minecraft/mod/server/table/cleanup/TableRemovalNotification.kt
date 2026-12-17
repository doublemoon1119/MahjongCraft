package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket

/**
 * 桌子清理前捕捉的通知來源與追蹤者，不在清理後重新查原生位置。
 *
 * @property ticket 原桌子與 session 身分。
 * @param connections 清理前已確認追蹤原位置的玩家當時的連線。
 */
class TableRemovalNotification(
    val ticket: TableStateTicket,
    connections: Set<ObserverConnection>,
) {
    /** 不與呼叫端可變集合共用的連線快照。 */
    val connections: Set<ObserverConnection> = connections.toSet()
}
