package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.RegisteredSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.AiCharacterCapabilityDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.AiCharacterCapabilityRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SeatPlacementRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.SeatProviderRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.TablePropKindRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0.SeatPlacementDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.TileMascotCharacterProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.BuiltInSeatProviderIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolPlacementProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.FaceUpTileTablePropKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.ScoringStickTablePropKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropTileFaceCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity

/**
 * 提供內建原生桌面物件與座位 provider 的 extension。
 *
 * @property seatProvider 內建麻將凳座位 provider。
 * @property tileAssets 公開展示牌的資源與規則外觀。
 * @property componentViews 公開展示牌保存組件公開效果所用的轉換。
 * @property tileLayoutProfiles 公開展示牌依規則取得的牌大小。
 */
internal class BuiltInNativeMahjongExtension(
    private val seatProvider: SeatProvider<ServerLevel, Entity>,
    private val tileAssets: MinecraftTileAssetRegistry,
    private val componentViews: ComponentViewPersistenceRegistry,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
) : NativeMahjongExtension {
    /** 內建原生 extension 的穩定識別碼。 */
    override val id: String = MahjongCraftMetadata.id("builtin")

    /** 登記點棒與公開展示牌，兩者共用桌面物件規劃流程。 */
    override fun registerTablePropKinds(registry: TablePropKindRegistrar) {
        registry.register(ScoringStickTablePropKind)
        registry.register(FaceUpTileTablePropKind(tileAssets, TablePropTileFaceCodec(componentViews), tileLayoutProfiles))
    }

    /** 登記內建麻將凳座位 provider。 */
    override fun registerSeatProviders(registry: SeatProviderRegistrar) = registry.register(RegisteredSeatProvider(BuiltInSeatProviderIds.MAHJONG_STOOL, seatProvider))

    /** 內建牌體角色與第三方共用世界能力登記流程。 */
    override fun registerAiCharacterCapabilities(registry: AiCharacterCapabilityRegistrar) {
        registry.register(AiCharacterCapabilityDefinition(BuiltInAiCharacters.TILE_MASCOT_CAPABILITY_ID, TileMascotCharacterProvider))
    }

    /** 內建凳子沿用物品放置能力，不直接寫入方塊。 */
    override fun registerSeatPlacements(registry: SeatPlacementRegistrar) {
        registry.register(SeatPlacementDefinition(BuiltInSeatProviderIds.MAHJONG_STOOL, MahjongStoolPlacementProvider))
    }
}
