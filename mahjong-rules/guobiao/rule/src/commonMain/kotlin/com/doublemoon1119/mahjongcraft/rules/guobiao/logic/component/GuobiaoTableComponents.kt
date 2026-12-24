package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component

import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將桌況使用的私有流程組件。 */
object GuobiaoTableComponents {
    /** 摸牌後已亮出、尚待補牌的花牌。 */
    val PENDING_FLOWER_REPLACEMENT: ComponentType<GuobiaoPendingFlowerReplacement> = ComponentType(
        id = MahjongCraftMetadata.id("guobiao/table/pending_flower_replacement"),
        valueClass = GuobiaoPendingFlowerReplacement::class,
        copyValue = { it.copy() },
        target = BuiltInComponentOwners.TABLE,
    )

    /** 開局詢問各家是否補花的進度。 */
    val OPENING_FLOWER_PROGRESS: ComponentType<GuobiaoOpeningFlowerProgress> = ComponentType(
        id = MahjongCraftMetadata.id("guobiao/table/opening_flower_progress"),
        valueClass = GuobiaoOpeningFlowerProgress::class,
        copyValue = { it.copy(keptPlayerIds = it.keptPlayerIds.toSet(), deferredFlowerIds = it.deferredFlowerIds.toSet()) },
        target = BuiltInComponentOwners.TABLE,
    )
}
