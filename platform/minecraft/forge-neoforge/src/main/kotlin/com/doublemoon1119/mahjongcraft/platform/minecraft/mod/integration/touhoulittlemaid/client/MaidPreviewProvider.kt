package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.measureEntityModelHeight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.MaidCharacter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.TouhouLittleMaidIntegration
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Entity

/** 依記錄的模型建立一隻只用來顯示的女僕，不加入世界。 */
internal object MaidPreviewProvider : AiCharacterPreviewProvider {
    override fun create(world: ClientLevel, character: AiCharacterDefinition): AiCharacterPreviewHandle? = TouhouLittleMaidIntegration.calls.call(null) {
        val maid = EntityMaid(world)
        character.preview?.parameters?.get(MaidCharacter.MODEL_PARAMETER)?.let(maid::setModelId)
        MaidPreview(maid)
    }

    /**
     * 只用來顯示的女僕。
     *
     * @property maid 沒有加入世界的女僕。
     */
    private class MaidPreview(private val maid: EntityMaid) : AiCharacterPreviewHandle {
        override val entity: Entity get() = maid

        /** 女僕的頭部。量不出模型的高度時，當作一般體型。 */
        override val portraitRegion: AiCharacterPreviewRegion
            get() = MaidPortrait.region(
                canvasSize = maxOf(maid.bbHeight, maid.bbWidth),
                eyeHeight = maid.eyeHeight,
                modelHeight = TouhouLittleMaidIntegration.calls.call(null) { measureEntityModelHeight(entity = maid, halfWidth = MaidPortrait.HEAD_HALF_WIDTH) },
            )

        override fun close() = maid.discard()
    }
}
