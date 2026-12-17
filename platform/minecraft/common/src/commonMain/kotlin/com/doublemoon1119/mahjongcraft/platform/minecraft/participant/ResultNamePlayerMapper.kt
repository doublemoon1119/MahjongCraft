package com.doublemoon1119.mahjongcraft.platform.minecraft.participant

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot

/**
 * 只取出結果聊天解析名稱用到的欄位。
 *
 * @param playerId 同一場的成員編號。
 * @return 名稱資料。
 */
fun AiCharacterSnapshot.toResultNameDto(playerId: String): ResultNamePlayerDto = ResultNamePlayerDto(playerId, characterId, definition?.nameKey, displayName)

/**
 * 由結果聊天的名稱資料建立只含名稱欄位的角色快照，不含外觀與預覽。
 *
 * @return 名稱解析結果與原角色描述相同的快照。
 * @throws IllegalArgumentException 識別碼、翻譯鍵或名稱不合規格時。
 */
fun ResultNamePlayerDto.toCharacterSnapshot(): AiCharacterSnapshot = AiCharacterSnapshot(
    characterId = characterId,
    definition = nameKey?.let { AiCharacterDefinition(id = characterId, nameKey = it, face = null, worldCapabilityId = null, preview = null) },
    displayName = displayName,
)
