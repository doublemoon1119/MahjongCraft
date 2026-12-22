package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterProvider
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid

/** 對局中借用坐在桌旁的女僕，不生成新的女僕。 */
internal object MaidCharacterProvider : AiCharacterProvider {
    override fun acquire(context: AiCharacterContext): AiCharacterHandle? {
        val maid = context.participant as? EntityMaid ?: return null
        if (maid.level() !== context.world || !maid.isAlive) return null
        return MaidCharacterHandle(maid, context.playerId)
    }
}
