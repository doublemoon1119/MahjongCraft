package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.entity.MahjongTableBlockEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType

/** MahjongCraft 方塊與方塊實體的集中登記點。各項目登記完成後才能讀取。 */
object ModBlocks {
    /** 登記完成後可讀取 [woodenMahjongTable] 的項目。 */
    internal lateinit var woodenMahjongTableEntry: RegisteredEntry<Block>

    /** 登記完成後可讀取 [concreteMahjongTable] 的項目。 */
    internal lateinit var concreteMahjongTableEntry: RegisteredEntry<Block>

    /** 登記完成後可讀取 [woodenMahjongStool] 的項目。 */
    internal lateinit var woodenMahjongStoolEntry: RegisteredEntry<Block>

    /** 登記完成後可讀取 [plasticMahjongStool] 的項目。 */
    internal lateinit var plasticMahjongStoolEntry: RegisteredEntry<Block>

    /** 登記完成後可讀取 [mahjongTableBlockEntity] 的項目。 */
    internal lateinit var mahjongTableBlockEntityEntry: RegisteredEntry<BlockEntityType<MahjongTableBlockEntity>>

    /** 統一木製外觀、深綠桌面與四腳碰撞 profile 的麻將桌。 */
    val woodenMahjongTable: Block
        get() = woodenMahjongTableEntry.get()

    /** 統一混凝土外觀、深綠桌面與中央柱碰撞 profile 的麻將桌。 */
    val concreteMahjongTable: Block
        get() = concreteMahjongTableEntry.get()

    /** 狹長剝皮橡木外觀、外張斜腳與完整支架碰撞的麻將凳。 */
    val woodenMahjongStool: Block
        get() = woodenMahjongStoolEntry.get()

    /** 亮紅塑膠外觀、鏤空側面與完整外框碰撞的麻將凳。 */
    val plasticMahjongStool: Block
        get() = plasticMahjongStoolEntry.get()

    /** 麻將桌方塊實體型別。 */
    val mahjongTableBlockEntity: BlockEntityType<MahjongTableBlockEntity>
        get() = mahjongTableBlockEntityEntry.get()
}
