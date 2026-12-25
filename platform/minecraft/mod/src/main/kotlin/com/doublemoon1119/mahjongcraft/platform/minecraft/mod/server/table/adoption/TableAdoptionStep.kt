package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import net.minecraft.world.entity.Entity

/** [TableAdoption.prepare] 判斷的下一步。 */
sealed interface TableAdoptionStep {
    /** 存檔中的實體還沒全部載入：桌子維持等待，之後再判斷。 */
    data object Wait : TableAdoptionStep

    /**
     * 沒有桌面紀錄或條件不成立：照原本的方式清掉重擺。
     *
     * @property presented 存檔時桌上呈現的內容，重擺時用來沿用已經攤開過的手牌順序。沒有時為 null。
     */
    data class Rebuild(val presented: PresentedTableRecord?) : TableAdoptionStep

    /**
     * 可以接手存檔中的桌面。
     *
     * @property record 桌面紀錄。
     * @property game 場地目前的對局。沒有對局時為 null。
     * @property members 保存名單中已載入的實體。
     */
    data class Adopt(val record: TableAdoptionRecord, val game: Game?, val members: List<Entity>) : TableAdoptionStep
}
