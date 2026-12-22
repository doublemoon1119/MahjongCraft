package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomParticipant
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomParticipantProvider
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.schedule.Activity
import kotlin.uuid.Uuid

/** 辨識可以打麻將的女僕：使用麻將工作模式，而且正在工作或空閒時段。不限制主人是誰。 */
internal object MaidParticipantProvider : RoomParticipantProvider {
    override fun describe(entity: Entity): RoomParticipant? = TouhouLittleMaidIntegration.calls.call(null) {
        if (entity is EntityMaid && canPlay(entity)) RoomParticipant(MaidCharacter.of(entity), BuiltInAiStrategyKeys.BEGINNER) else null
    }

    override fun canJoin(entity: Entity, hostId: Uuid): Boolean = true

    /**
     * 女僕目前的工作模式與作息是否允許她坐在麻將桌旁。
     *
     * @param maid 女僕。
     * @return 可以時為 true。
     */
    fun canPlay(maid: EntityMaid): Boolean = maid.isAlive && maid.task is MahjongMaidTask && maid.scheduleDetail.let { it == Activity.WORK || it == Activity.IDLE }
}
