package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.ArrangedTile
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 各桌最後一次呈現的場次、桌況與擺放。之後同一場的步驟與它比較。
 *
 * - 一個伺服器 session 一份，由發布器、session 狀態與中止效果共用。
 * - 回房只移除擷取當下的那一份（[removeIfSame]），中止只移除那一場的（[removeMatch]），所以之後才寫入的新呈現不受影響。
 */
class PresentedTables {
    /** 各桌的呈現結果。 */
    private val byVenue = ConcurrentHashMap<Uuid, PresentedTable>()

    /**
     * 桌子最後一次呈現的結果。
     *
     * @param venueId 桌子識別碼。
     * @return 呈現結果。沒有時為 null。
     */
    internal operator fun get(venueId: Uuid): PresentedTable? = byVenue[venueId]

    /**
     * 記錄桌子最後一次呈現的結果。
     *
     * @param venueId 桌子識別碼。
     * @param presented 呈現結果。
     */
    internal operator fun set(venueId: Uuid, presented: PresentedTable) {
        byVenue[venueId] = presented
    }

    /**
     * 只在桌子已有呈現結果時更新。
     *
     * @param venueId 桌子識別碼。
     * @param transform 收到目前的結果，回傳新的結果；回傳 null 時移除。
     */
    internal fun update(venueId: Uuid, transform: (PresentedTable) -> PresentedTable?) {
        byVenue.computeIfPresent(venueId) { _, presented -> transform(presented) }
    }

    /**
     * 丟棄不屬於 [matchId] 的呈現結果。
     *
     * @param venueId 桌子識別碼。
     * @param matchId 保留的場次。
     */
    internal fun keepMatch(venueId: Uuid, matchId: Uuid) {
        update(venueId) { presented -> presented.takeIf { it.matchId == matchId } }
    }

    /**
     * 移除桌子的呈現結果。
     *
     * @param venueId 桌子識別碼。
     */
    internal fun remove(venueId: Uuid) {
        byVenue.remove(venueId)
    }

    /**
     * 只在桌子目前的呈現結果就是 [expected] 這一份（同一個物件）時移除。內容相等的另一份不算。
     *
     * @param venueId 桌子識別碼。
     * @param expected 擷取的呈現結果。
     */
    internal fun removeIfSame(venueId: Uuid, expected: PresentedTable) {
        update(venueId) { presented -> presented.takeUnless { it === expected } }
    }

    /**
     * 只在桌子的呈現結果屬於 [matchId] 時移除。
     *
     * @param venueId 桌子識別碼。
     * @param matchId 要移除的場次。
     */
    internal fun removeMatch(venueId: Uuid, matchId: Uuid) {
        update(venueId) { presented -> presented.takeUnless { it.matchId == matchId } }
    }

    /** 伺服器 session 結束時清空。 */
    fun clear() {
        byVenue.clear()
    }
}

/**
 * 一張桌子最後一次呈現的結果。
 *
 * @property matchId 呈現所屬的場次。
 * @property openingGeneration 呈現所屬的開局世代。
 * @property tableState 呈現的桌況。
 * @property arrangement 依 [tableState] 算出的擺放。還沒有在主執行緒算出時為 null。
 */
internal data class PresentedTable(
    val matchId: Uuid,
    val openingGeneration: Long,
    val tableState: TableState,
    val arrangement: Map<Uuid, ArrangedTile>?,
) {
    /**
     * 這次呈現是否晚於同一場的（[openingGeneration]、[roundSerial]），依開局世代、再依局序比較。
     *
     * @param openingGeneration 要比較的開局世代。
     * @param roundSerial 要比較的局序。
     * @return 這次呈現較晚時為 true。
     */
    fun isLaterThan(openingGeneration: Long, roundSerial: Int): Boolean = this.openingGeneration > openingGeneration ||
        (this.openingGeneration == openingGeneration && tableState.roundSerial > roundSerial)
}
