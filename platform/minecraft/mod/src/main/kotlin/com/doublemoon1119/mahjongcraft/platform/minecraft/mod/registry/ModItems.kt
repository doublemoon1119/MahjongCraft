package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import net.minecraft.world.item.Item

/** MahjongCraft 一般物品的集中登記點。各物品登記完成後才能讀取。 */
object ModItems {
    /** 登記完成後可讀取 [MAHJONG_DICE] 的項目。 */
    internal lateinit var mahjongDiceEntry: RegisteredEntry<Item>

    /** 登記完成後可讀取 [MAHJONG_TILE] 的項目。 */
    internal lateinit var mahjongTileEntry: RegisteredEntry<Item>

    /** 登記完成後可讀取 [MAHJONG_HANDBOOK] 的項目。 */
    internal lateinit var mahjongHandbookEntry: RegisteredEntry<Item>

    /** 登記完成後可讀取 [MAHJONG_SCORING_STICK] 的項目。 */
    internal lateinit var mahjongScoringStickEntry: RegisteredEntry<Item>

    /** 登記完成後可讀取 [MAHJONG_RULERS] 各項的項目。 */
    internal lateinit var mahjongRulerEntries: Map<MahjongRulerColor, RegisteredEntry<Item>>

    /** 可放置自由測試骰子的麻將骰子 item。 */
    val MAHJONG_DICE: Item
        get() = mahjongDiceEntry.get()

    /** 單一物品類型表示所有麻將牌面的 item。 */
    val MAHJONG_TILE: Item
        get() = mahjongTileEntry.get()

    /** 可由原版書與麻將牌合成的手冊，拿在手上按右鍵開啟麻將手冊快捷畫面。 */
    val MAHJONG_HANDBOOK: Item
        get() = mahjongHandbookEntry.get()

    /** 單一物品類型表示所有點棒面額的 item。 */
    val MAHJONG_SCORING_STICK: Item
        get() = mahjongScoringStickEntry.get()

    /** 每種顏色各一個的牌尺 item，依 [MahjongRulerColor] 的順序排列。 */
    val MAHJONG_RULERS: Map<MahjongRulerColor, Item> by lazy {
        mahjongRulerEntries.mapValues { (_, entry) -> entry.get() }
    }
}
