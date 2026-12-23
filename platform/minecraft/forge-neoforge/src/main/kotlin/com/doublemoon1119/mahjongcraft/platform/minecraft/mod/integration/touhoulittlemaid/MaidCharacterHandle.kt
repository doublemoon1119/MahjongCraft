package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterDiscardAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.behavior.PositionTracker
import net.minecraft.world.entity.ai.memory.MemoryModuleType
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid

/**
 * 對局中的女僕：出牌時揮手，轉頭看向打出的牌，換位時坐到新的席位。
 *
 * 女僕坐著時本來就不會走動，不需要暫停她的行為。
 *
 * @property maid 本次借用的女僕。
 * @property playerId 她在這場對局的玩家 UUID。
 */
internal class MaidCharacterHandle(
    private val maid: EntityMaid,
    private val playerId: Uuid,
) : AiCharacterHandle {
    /** 目前設定的注視目標，用來分辨不是由這裡設定的注視。 */
    private var gaze: PositionTracker? = null

    override val entity: Entity get() = maid

    override val ownership: AiCharacterOwnership = AiCharacterOwnership.BORROWED

    override fun prepare(): Boolean {
        if (!maid.isAlive) return false
        MaidFavorability.rememberPlayer(playerId, maid)
        return true
    }

    override fun release() = lookAt(null)

    override fun seatAssigned(request: SeatRequest) {
        if (!MahjongRooms.trySit(maid, request)) {
            // 還坐在換位前的席位時先起身；坐在其他載具上時不動。坐不下時由女僕的入座行為再試。
            if (MaidSeatMarker.isSeated(maid)) TouhouLittleMaidIntegration.calls.cleanUp { maid.stopRiding() }
            if (!MahjongRooms.trySit(maid, request)) return
        }
        MaidSeatMarker.remember(maid)
    }

    override fun animate(action: AiCharacterAction) {
        if (action is AiCharacterDiscardAction) TouhouLittleMaidIntegration.calls.call(Unit) { maid.swing(InteractionHand.MAIN_HAND) }
    }

    override fun lookAt(target: Vec3?) {
        val brain = maid.brain
        if (target != null) {
            gaze = FixedPosition(target).also { brain.setMemory(MemoryModuleType.LOOK_TARGET, it) }
            return
        }
        if (gaze != null && brain.getMemory(MemoryModuleType.LOOK_TARGET).orElse(null) === gaze) brain.eraseMemory(MemoryModuleType.LOOK_TARGET)
        gaze = null
    }

    /**
     * 固定的注視位置。
     *
     * @property position 注視的位置。
     */
    private class FixedPosition(private val position: Vec3) : PositionTracker {
        override fun currentPosition(): Vec3 = position

        override fun currentBlockPosition(): BlockPos = BlockPos.containing(position)

        override fun isVisibleBy(entity: LivingEntity): Boolean = true
    }
}
