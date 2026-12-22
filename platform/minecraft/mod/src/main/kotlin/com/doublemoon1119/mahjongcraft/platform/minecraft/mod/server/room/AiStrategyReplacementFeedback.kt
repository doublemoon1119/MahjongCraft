package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.room.AiStrategyReplacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.aiPlayerDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.usesNumberedAiName
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import kotlin.uuid.Uuid

/**
 * 把換規則時更換的 AI 策略轉成通知，名稱與房間畫面上的相同。
 *
 * @param room 更換後的房間。
 * @param replacements 這次更換的 AI。
 * @param ruleModuleId 房間的新規則。
 * @param characters 房間 AI 的公開角色描述。
 * @return 每位更換的 AI 一則通知，依 [replacements] 的順序排列。
 */
internal fun aiStrategyReplacementFeedback(
    room: Room,
    replacements: List<AiStrategyReplacement>,
    ruleModuleId: String,
    characters: Map<Uuid, AiCharacterSnapshot>,
): List<MinecraftPlayerFeedback.AiStrategyReplaced> = replacements.map { replacement ->
    val character = characters[replacement.playerId]
    MinecraftPlayerFeedback.AiStrategyReplaced(
        aiName = aiPlayerDisplayName(replacement.playerId, room.aiPlayerIds, characters),
        aiNameTranslationKey = character?.definition?.nameKey.takeIf { character?.displayName == null && !character.usesNumberedAiName() },
        oldStrategyKey = replacement.previousKey,
        newStrategyKey = replacement.newKey,
        ruleModuleId = ruleModuleId,
    )
}
