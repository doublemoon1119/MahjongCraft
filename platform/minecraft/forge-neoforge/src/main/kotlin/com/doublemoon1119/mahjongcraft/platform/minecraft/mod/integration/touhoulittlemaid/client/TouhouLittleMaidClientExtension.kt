package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.client

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.AiCharacterPreviewRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongClientExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.MaidCharacter

/** 登記女僕在房間畫面與牌譜回放中的模型預覽。 */
internal class TouhouLittleMaidClientExtension : NativeMahjongClientExtension {
    override val id: String = MahjongCraftMetadata.id("touhou_little_maid")

    override fun registerCharacterPreviews(registry: AiCharacterPreviewRegistrar) {
        registry.register(AiCharacterPreviewDefinition(MaidCharacter.ID, MaidPreviewProvider))
    }
}
