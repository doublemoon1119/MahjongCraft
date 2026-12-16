package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipClaimResult
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import kotlin.uuid.Uuid

/**
 * 讓已發布為場地參與者的玩家占用這個場地，例如玩家重新回到所在的牌桌。
 *
 * 在倉庫互斥鎖內以已發布的場地確認玩家仍是參與者（等待中的房間成員或對局的玩家），見 [PlayerMembershipRepository.claimIf]。
 *
 * @param roomRepository 讀取已發布的場地。
 * @param playerId 玩家。
 * @param venueId 場地。
 * @return 占用的結果。玩家已不是參與者時為 [MembershipClaimResult.STALE]。
 */
suspend fun PlayerMembershipRepository.claimPublishedParticipant(roomRepository: RoomRepository, playerId: Uuid, venueId: Uuid): MembershipClaimResult = claimIf(playerId, venueId) { roomRepository.getPublishedVenue(venueId).isParticipant(playerId) }
