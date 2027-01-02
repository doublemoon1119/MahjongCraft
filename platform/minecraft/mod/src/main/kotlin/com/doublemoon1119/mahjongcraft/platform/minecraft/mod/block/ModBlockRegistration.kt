package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.entity.MahjongTableBlockEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.MahjongBlockEntityTypes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModBlocks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.blockItemProperties
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.copyBlockProperties
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.registeredAs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.material.PushReaction

/** 登記 MahjongCraft 方塊、方塊物品與方塊實體型別，結果寫入 [ModBlocks]。 */
object ModBlockRegistration {
    /**
     * 登記麻將桌與麻將凳方塊、對應物品與方塊實體型別。
     *
     * 桌子與凳子都強制視為實心：細長或沒有碰撞的部件依形狀推算會被判定為不實心，水流會沖掉不實心的方塊。
     *
     * @param registrar 寫入登記表的方式。
     * @param sitOnStool 讓玩家坐上凳子；所屬存檔沒有就緒時不坐下。
     */
    fun register(registrar: ModRegistrar, sitOnStool: (ServerLevel, BlockPos, Player) -> Unit) {
        ModBlocks.woodenMahjongTableEntry = registrar.registerTable(
            path = "wooden_mahjong_table",
            design = MahjongTableDesign.FOUR_LEG,
            baseBlock = Blocks.OAK_PLANKS,
        )
        ModBlocks.concreteMahjongTableEntry = registrar.registerTable(
            path = "concrete_mahjong_table",
            design = MahjongTableDesign.PEDESTAL,
            baseBlock = Blocks.GRAY_CONCRETE,
        )
        ModBlocks.woodenMahjongStoolEntry = registrar.registerStool(
            path = "wooden_mahjong_stool",
            design = MahjongStoolDesign.WOODEN,
            settings = {
                BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(0.0f)
                    .sound(SoundType.WOOD)
                    .forceSolidOn()
            },
            sitOnStool = sitOnStool,
        )
        ModBlocks.plasticMahjongStoolEntry = registrar.registerStool(
            path = "plastic_mahjong_stool",
            design = MahjongStoolDesign.PLASTIC,
            settings = {
                BlockBehaviour.Properties.of()
                    .mapColor(MapColor.FIRE)
                    .strength(0.0f)
                    .sound(SoundType.SCAFFOLDING)
                    .forceSolidOn()
            },
            sitOnStool = sitOnStool,
        )
        ModBlocks.mahjongTableBlockEntityEntry = registrar.register(
            registry = Registries.BLOCK_ENTITY_TYPE,
            id = resourceId(MinecraftModMetadata.MOD_ID, "mahjong_table"),
        ) {
            MahjongBlockEntityTypes.create(
                { pos, state -> MahjongTableBlockEntity(ModBlocks.mahjongTableBlockEntity, pos, state) },
                ModBlocks.woodenMahjongTable,
                ModBlocks.concreteMahjongTable,
            )
        }
    }

    /**
     * 登記具有指定 ID 與碰撞 profile 的麻將桌方塊及 BlockItem。
     *
     * @param path 方塊 registry 路徑。
     * @param design 桌面外觀與碰撞設計。
     * @param baseBlock 提供材質設定基礎的原版方塊。
     * @return 登記完成後可讀取方塊的項目。
     */
    private fun ModRegistrar.registerTable(
        path: String,
        design: MahjongTableDesign,
        baseBlock: Block,
    ): RegisteredEntry<Block> = registerWithItem(path) { id ->
        MahjongTableBlock(
            settings = copyBlockProperties(baseBlock)
                .registeredAs(id)
                .strength(2.5f)
                .pushReaction(PushReaction.BLOCK)
                .forceSolidOn(),
            design = design,
        )
    }

    /**
     * 登記具有指定固定款式的單方塊麻將凳及 BlockItem。
     *
     * @param path 方塊 registry 路徑。
     * @param design 麻將凳外觀與碰撞設計。
     * @param settings 建立原版方塊設定的函式。
     * @param sitOnStool 讓玩家坐上凳子。
     * @return 登記完成後可讀取方塊的項目。
     */
    private fun ModRegistrar.registerStool(
        path: String,
        design: MahjongStoolDesign,
        settings: () -> BlockBehaviour.Properties,
        sitOnStool: (ServerLevel, BlockPos, Player) -> Unit,
    ): RegisteredEntry<Block> = registerWithItem(path) { id ->
        MahjongStoolBlock(
            settings = settings().registeredAs(id),
            design = design,
            sitOnStool = sitOnStool,
        )
    }

    /**
     * 以同一個 ID 登記方塊與它的 BlockItem。
     *
     * @param path 方塊與物品的登記路徑。
     * @param factory 以登記 ID 建立方塊的函式。
     * @return 登記完成後可讀取方塊的項目。
     */
    private fun ModRegistrar.registerWithItem(path: String, factory: (Identifier) -> Block): RegisteredEntry<Block> {
        val id = resourceId(MinecraftModMetadata.MOD_ID, path)
        val block = register(registry = Registries.BLOCK, id = id) { factory(id) }
        register(registry = Registries.ITEM, id = id) { BlockItem(block.get(), blockItemProperties(id)) }
        return block
    }
}
