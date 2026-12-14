package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

/**
 * 一批待寫候選場次在同一次 SQLite 交易中的分類。同一場兩者都有時，呼叫端以墓碑優先。
 *
 * @property tombstoned 其中已清理（有墓碑）的場次 ID。
 * @property archived 其中已有 Replay 的場次 ID。
 */
internal data class HistoryPendingClassification(val tombstoned: Set<String>, val archived: Set<String>)
