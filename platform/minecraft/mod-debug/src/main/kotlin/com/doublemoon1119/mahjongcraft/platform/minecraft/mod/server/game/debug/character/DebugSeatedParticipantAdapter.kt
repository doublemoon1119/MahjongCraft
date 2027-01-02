package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character

import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterPreview
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomParticipant
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomParticipantProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.commandTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import kotlin.uuid.Uuid

/** 只在開發環境登記的最小借用 adapter，以已入座護甲座驗證正式公開接點。 */
internal object DebugSeatedParticipantAdapter {
    /** 登記描述、世界能力與預覽能力共用的完整 ID。 */
    const val ID: String = "mahjongcraft:debug/seated_participant"

    /** 只辨識明確由測試建立的護甲座。 */
    const val TAG: String = "mahjongcraft_debug_participant"

    /** 將測試工作授權綁到指定房主，而非任意附近房間。 */
    const val OWNER_TAG_PREFIX: String = "mahjongcraft_debug_owner_"

    /** 有這個標記的護甲座要求只適用三麻的策略，用來驗證房間規則對加入資格的影響。 */
    const val RULE_BOUND_TAG: String = "mahjongcraft_debug_rule_bound"

    /** 不依賴現場實體的公開外觀描述，頭像驗證模型備援。 */
    val CHARACTER: AiCharacterDefinition = AiCharacterDefinition(ID, BuiltInAiCharacters.TILE_MASCOT_NAME_KEY, null, ID, AiCharacterPreview(ID, emptyMap()))

    /** 只描述與驗證，不在辨識時接管或改動世界。 */
    val PARTICIPANT: RoomParticipantProvider = object : RoomParticipantProvider {
        override fun describe(entity: Entity): RoomParticipant? = if (entity is ArmorStand && TAG in entity.commandTags) RoomParticipant(CHARACTER, strategyKey(entity.commandTags)) else null

        override fun canJoin(entity: Entity, hostId: Uuid): Boolean = authorized(entity.commandTags, hostId)
    }

    /**
     * 測試實體要求的策略。
     *
     * @param tags 實體已保存的測試標記。
     * @return 有 [RULE_BOUND_TAG] 時為只適用三麻的策略，否則為任何規則都能用的隨機策略。
     */
    private fun strategyKey(tags: Set<String>): String = if (RULE_BOUND_TAG in tags) DebugScriptedAiStrategy.PULL_NORTH_FIRST_KEY else RandomAiStrategy.KEY

    /** 護甲座沒有尋路 AI，借用期間無須改動原生行為或保存旗標。 */
    val WORLD: AiCharacterProvider = AiCharacterProvider { context ->
        val actor = context.participant as? ArmorStand ?: return@AiCharacterProvider null
        object : AiCharacterHandle {
            override val entity: Entity = actor

            override val ownership: AiCharacterOwnership = AiCharacterOwnership.BORROWED

            override fun prepare(): Boolean = actor.isAlive

            override fun release() = Unit
        }
    }

    /**
     * 只接受建立測試實體的房主，不將一般座位辨識當成工作授權。
     *
     * @param tags 實體已保存的測試標記。
     * @param hostId 房主。
     * @return 該實體已明確允許加入此房主的房間時為 true。
     */
    fun authorized(tags: Set<String>, hostId: Uuid): Boolean = TAG in tags && "$OWNER_TAG_PREFIX$hostId" in tags
}
