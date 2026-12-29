package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiCharacterRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.RegisteredSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterCapabilityDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomParticipantDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.AiCharacterCapabilityRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.RoomParticipantRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SeatProviderRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SittingHeightRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0.SittingHeightDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongExtension

/** 登記女僕的角色、入座資格、世界角色能力、坐姿高度，以及可以坐在麻將桌旁的車萬女僕的椅子。 */
internal class TouhouLittleMaidExtension :
    MahjongExtension,
    MinecraftMahjongExtension,
    NativeMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("touhou_little_maid")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) = Unit

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = Unit

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) = Unit

    override fun registerAiCharacters(registry: AiCharacterRegistrar) {
        registry.register(MaidCharacter.DEFAULT)
    }

    override fun registerAiCharacterCapabilities(registry: AiCharacterCapabilityRegistrar) {
        registry.register(AiCharacterCapabilityDefinition(MaidCharacter.ID, MaidCharacterProvider))
    }

    override fun registerRoomParticipants(registry: RoomParticipantRegistrar) {
        registry.register(RoomParticipantDefinition(MaidCharacter.ID, MaidParticipantProvider))
    }

    override fun registerSeatProviders(registry: SeatProviderRegistrar) {
        registry.register(RegisteredSeatProvider(id = MahjongCraftMetadata.id("touhou_little_maid/chair"), provider = MaidChairSeatProvider, priority = 0))
    }

    override fun registerSittingHeights(registry: SittingHeightRegistrar) {
        registry.register(SittingHeightDefinition(entityTypeId = "touhou_little_maid:maid", height = MAID_SITTING_HEIGHT))
    }

    private companion object {
        /** 女僕模型的坐姿高度。她坐下時雙腿往前平伸，屁股幾乎與腳底同高。 */
        const val MAID_SITTING_HEIGHT = 0.1
    }
}
