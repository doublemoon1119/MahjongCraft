package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot

/**
 * 取得仍能接續的對局，包含進行中的對局與隔離轉移中的場次。
 *
 * @return 對局識別碼的文字形式。
 */
internal fun AuthoritativeStateSnapshot.continuableMatchIds(): Set<String> = games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
    historyRecordingState.transfersByMatchId.keys.map { it.toString() }
