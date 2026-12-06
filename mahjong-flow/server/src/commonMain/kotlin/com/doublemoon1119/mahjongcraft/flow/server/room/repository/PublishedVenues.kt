package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import kotlin.uuid.Uuid

/**
 * 從這份權威狀態讀出 [venueId] 的場地內容。
 *
 * @param venueId 場地識別碼。
 * @return 場地目前的房間與對局參與者。
 */
internal fun AuthoritativeStateSnapshot.publishedVenue(venueId: Uuid): PublishedVenue = PublishedVenue(room = rooms[venueId], gameParticipantIds = games[venueId]?.roomPlayerIds)
