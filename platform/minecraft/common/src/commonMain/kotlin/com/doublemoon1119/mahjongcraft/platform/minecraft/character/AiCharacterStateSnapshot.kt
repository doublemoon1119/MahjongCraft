package com.doublemoon1119.mahjongcraft.platform.minecraft.character

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import kotlin.uuid.Uuid

/**
 * 同一次發布的牌局與角色保存封套。
 *
 * @property authoritative 這次提交的權威牌局。
 * @property characters 同一次擷取的角色資料。無法讀取時為 null，禁止修改選擇。
 * @property sessionId 這次載入的 session 身分。
 * @property revision 這次 session 內單調增加的版本。
 * @property claimedParticipants 由同一份名冊重建的來源反向索引，不另外保存。
 */
data class AiCharacterStateSnapshot(
    val authoritative: AuthoritativeStateSnapshot,
    val characters: AiCharacterMetadata?,
    val sessionId: Uuid,
    val revision: Long,
    val claimedParticipants: Map<RoomParticipantIdentity, Uuid> = emptyMap(),
) {
    /**
     * 一張桌子上各 AI 目前的角色：對局中使用開局時固定的外觀，房間中使用目前的選擇。
     *
     * @param tableId 要查詢的桌子。
     * @param registry 查詢角色描述的登記。
     * @return 依 AI UUID 索引的角色。角色資料無法讀取時為空。
     */
    fun tableCharacters(tableId: Uuid, registry: AiCharacterRegistry): Map<Uuid, AiCharacterSnapshot> {
        val metadata = characters ?: return emptyMap()
        val game = authoritative.games[tableId]
        if (game != null) return metadata.matchPlayers(game.matchId)
        return metadata.selectedPlayers(tableId).mapValues { (playerId, id) -> metadata.participant(playerId) ?: AiCharacterSnapshot(id, registry.find(id)) }
    }
}
