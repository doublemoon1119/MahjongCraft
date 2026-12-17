package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * [TablePropKind] 建立的 entity 都必須實作的擁有者資料：所屬場地與場次。
 *
 * - 呈現邊界在生成前呼叫 [assignMatchOwner] 寫入請求所屬的場次；沒有實作這個介面的 entity 不會生成。
 * - 呈現邊界只沿用、更新或移除擁有者等於請求場次的 entity；別場的 entity 視為不存在。
 * - 實作端把擁有者寫入實體存檔，並在伺服器端每個 tick 判斷擁有者是否仍是場地目前的場次，不是就移除自己
 *   （以 [isOwnerGone] 判斷）。讀不出擁有者的 entity 視為無效並移除。
 */
interface MatchOwnedTableProp {
    /** 所屬場地。尚未指派或保存資料無效時為 null。 */
    val managedTableId: Uuid?

    /** 所屬場次。尚未指派或保存資料無效時為 null。 */
    val managedMatchId: Uuid?

    /**
     * 指派這個物件的擁有者。
     *
     * @param tableId 所屬場地。
     * @param matchId 所屬場次。
     */
    fun assignMatchOwner(tableId: Uuid, matchId: Uuid)

    /** 擁有者判斷。 */
    companion object {
        /**
         * 判斷物件的擁有者是否已不是場地目前的場次。權威狀態暫時無法讀取時回傳 `false`，物件保留到能判斷為止。
         *
         * @param level 物件所在的伺服器世界。
         * @param prop 要判斷的物件。
         * @return 物件應移除時為 `true`。
         */
        fun isOwnerGone(level: ServerLevel, prop: MatchOwnedTableProp): Boolean = ManagedEntityOwnership.ofMatch(level, prop.managedTableId, prop.managedMatchId) == ManagedOwnership.GONE
    }
}
