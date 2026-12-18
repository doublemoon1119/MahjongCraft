package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/**
 * 四川麻將番種的分頁，排列順序即顯示順序。牌型依番數分頁，加番項目與直接封頂的項目各一頁。
 *
 * @property id 分頁 ID。
 * @property nameKey 分頁名稱翻譯鍵。
 */
internal enum class SichuanCatalogueCategory(val id: String, val nameKey: String) {
    /** 不帶番的平胡。 */
    Plain(MahjongCraftMetadata.id("sichuan/catalogue/category/plain"), "mahjongcraft.sichuan.rule_catalogue.category.plain"),

    /** 1 番的牌型。 */
    Fan1(MahjongCraftMetadata.id("sichuan/catalogue/category/fan_1"), "mahjongcraft.sichuan.rule_catalogue.category.fan_1"),

    /** 2 番的牌型。 */
    Fan2(MahjongCraftMetadata.id("sichuan/catalogue/category/fan_2"), "mahjongcraft.sichuan.rule_catalogue.category.fan_2"),

    /** 3 番的牌型。 */
    Fan3(MahjongCraftMetadata.id("sichuan/catalogue/category/fan_3"), "mahjongcraft.sichuan.rule_catalogue.category.fan_3"),

    /** 4 番的牌型。 */
    Fan4(MahjongCraftMetadata.id("sichuan/catalogue/category/fan_4"), "mahjongcraft.sichuan.rule_catalogue.category.fan_4"),

    /** 可以和牌型一起成立、各加一番的項目。 */
    Bonus(MahjongCraftMetadata.id("sichuan/catalogue/category/bonus"), "mahjongcraft.sichuan.rule_catalogue.category.bonus"),

    /** 直接以封頂計的項目。 */
    Cap(MahjongCraftMetadata.id("sichuan/catalogue/category/cap"), "mahjongcraft.sichuan.rule_catalogue.category.cap"),
    ;

    companion object {
        /**
         * 取得番種所在的分頁。
         *
         * @param type 番種。
         * @return 分頁。
         */
        fun of(type: SichuanFanType): SichuanCatalogueCategory = when {
            type == SichuanFanType.HEAVENLY_WIN || type == SichuanFanType.EARTHLY_WIN -> Cap
            !type.isPattern -> Bonus
            else -> when (type.fan) {
                0 -> Plain
                1 -> Fan1
                2 -> Fan2
                3 -> Fan3
                4 -> Fan4
                else -> error("No catalogue page for a ${type.fan}-fan pattern: $type")
            }
        }
    }
}
