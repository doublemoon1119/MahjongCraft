package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import kotlin.uuid.Uuid

/**
 * `/mahjongcraft room allow` 可以指定的一位被排除的參與者。
 *
 * @property previousPlayerId 被排除時的成員編號，解除排除時用它指定。
 * @property token 指令中代表這位參與者的文字。
 * @property name 參與者的名稱。
 * @property nameTranslationKey 名稱的翻譯鍵，有值時取代 [name]。
 */
data class ExcludedParticipantCandidate(
    val previousPlayerId: Uuid,
    val token: String,
    val name: String,
    val nameTranslationKey: String?,
)

/**
 * 依排除名單的順序列出可以指定的參與者。
 *
 * - 真人以使用者名稱指定。查不到名稱、名稱與前面的項目相同，或與 [reservedTokens] 相同時，以成員編號指定。
 * - AI 以 `ai_` 加上成員編號的前八碼指定，與輸入者的語言無關。名單改變後同一段文字仍指同一位，重送舊指令不會解除到別人。
 *
 * @param excluded 房間的排除名單。
 * @param playerName 查詢真人最後已知的使用者名稱。
 * @param characters 被排除的 AI 的公開角色描述。
 * @param reservedTokens 指令已用作其他意思的文字。
 * @return 每位被排除的參與者一筆，指定用的文字各不相同。
 */
internal fun excludedParticipantCandidates(
    excluded: Map<RoomParticipantIdentity, Uuid>,
    playerName: (Uuid) -> String?,
    characters: Map<Uuid, AiCharacterSnapshot>,
    reservedTokens: Set<String>,
): List<ExcludedParticipantCandidate> {
    val used = reservedTokens.toMutableSet()
    return excluded.map { (identity, previousPlayerId) ->
        val isPlayer = identity.sourceId == RoomParticipantIdentity.PLAYER_SOURCE
        val known = if (isPlayer) playerName(identity.subjectId) else "ai_${previousPlayerId.toString().take(AI_TOKEN_ID_LENGTH)}"
        val token = known?.takeIf(used::add) ?: previousPlayerId.toString()
        val character = characters[previousPlayerId]
        ExcludedParticipantCandidate(
            previousPlayerId = previousPlayerId,
            token = token,
            name = known.takeIf { isPlayer } ?: character?.displayName ?: token,
            nameTranslationKey = character?.takeIf { !isPlayer && it.displayName == null }?.definition?.nameKey,
        )
    }
}

/** AI 的指令文字取成員編號的前幾碼。 */
private const val AI_TOKEN_ID_LENGTH: Int = 8
