package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.itemProperties
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.registerItemStackFields
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import net.minecraft.core.registries.Registries
import net.minecraft.world.item.Item

/** 登記 MahjongCraft 一般物品，結果寫入 [ModItems]。 */
object ModItemRegistration {
    /**
     * 登記 MahjongCraft 的一般 item，以及物品保存資料需要的登記項目。
     *
     * @param registrar 寫入登記表的方式。
     */
    fun register(registrar: ModRegistrar) {
        registerItemStackFields(registrar)
        ModItems.mahjongDiceEntry = registrar.registerItem("mahjong_dice") { MahjongDiceItem(it) }
        ModItems.mahjongTileEntry = registrar.registerItem("mahjong_tile") { MahjongTileItem(it) }
        ModItems.mahjongHandbookEntry = registrar.registerItem("mahjong_handbook") { MahjongHandbookItem(it) }
        ModItems.mahjongScoringStickEntry = registrar.registerItem("mahjong_scoring_stick") { MahjongScoringStickItem(it) }
        ModItems.mahjongRulerEntries = MahjongRulerColor.entries.associateWith { color ->
            registrar.registerItem(color.itemPath) { MahjongRulerItem(color, it) }
        }
    }

    /**
     * 以 MahjongCraft 命名空間登記一個 item。
     *
     * @param path item 的登記路徑。
     * @param factory 以物品設定建立 item 的函式。
     * @return 登記完成後可讀取 item 的項目。
     */
    private fun ModRegistrar.registerItem(path: String, factory: (Item.Properties) -> Item): RegisteredEntry<Item> {
        val id = resourceId(MinecraftModMetadata.MOD_ID, path)
        return register(registry = Registries.ITEM, id = id) { factory(itemProperties(id)) }
    }
}
