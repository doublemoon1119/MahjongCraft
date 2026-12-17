package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import kotlin.uuid.Uuid

/**
 * 一個場地目前的決策計時器，以及這份內容的版本。
 *
 * @property version 場地內容每次改變（含變成沒有計時器）時配發的新版本，在同一個清除世代內不重複。
 * @property timers 以玩家索引的計時器。場地目前沒有計時器時為空。
 */
data class VenueDecisionTimers(
    val version: Long,
    val timers: Map<Uuid, ActiveDecisionTimer>,
)
