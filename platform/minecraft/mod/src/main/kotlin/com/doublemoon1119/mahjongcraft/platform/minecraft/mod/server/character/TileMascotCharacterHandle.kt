package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterDiscardAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity

/**
 * 內建角色保持面向牌桌，只提供出牌回饋。注視沿用介面的無動作預設。
 *
 * @property entity 尚未生成或正在接管的牌體角色。
 */
internal class TileMascotCharacterHandle(
    override val entity: MahjongBotEntity,
) : AiCharacterHandle {
    override val ownership: AiCharacterOwnership = AiCharacterOwnership.OWNED

    override fun prepare(): Boolean = !entity.isRemoved

    override fun release() = Unit

    override fun animate(action: AiCharacterAction) {
        if (action is AiCharacterDiscardAction) entity.swingHand()
    }

    override fun seatAssigned(request: SeatRequest) {
        entity.seatYaw = request.seat.yaw
        entity.setYRot(request.seat.yaw)
        entity.setXRot(0f)
    }
}
