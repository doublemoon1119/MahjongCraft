package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import kotlin.uuid.Uuid

/**
 * 持有中的場地寫入：同一次取得內依序做多筆寫入，每筆各自知道是否被採用。由 [holdingVenue] 建立。
 *
 * - 只在取得它的協程內依序使用，見 [VenueWriteProof]。
 * - 每筆寫入各自標明場地不可用時的許可，持有期間不換協程情境。
 *
 * @property proof 這次取得的寫入證明，交給同一場地的其他寫入（例如中止）作為 `held`。
 * @property repository 寫入的倉庫。
 */
internal class HeldVenueWrite(val proof: VenueWriteProof, private val repository: GameRepository) {
    /** 進行中的那筆寫入的採用紀錄。沒有寫入進行時為 null。 */
    private var current: AdoptionRecord? = null

    /** 持有的場地。 */
    val venueId: Uuid get() = proof.venueId

    /**
     * 收到提交回執：這個場地的回執代表進行中的那筆寫入已被採用。
     *
     * @param receipt 回執。
     */
    fun onReceipt(receipt: VenueCommitReceipt) {
        if (receipt.venueId == venueId) current?.adopted = true
    }

    /**
     * 以持有的證明寫入這個場地的對局，見 [GameRepository.updateGame]。
     *
     * 寫入被採用時（收到回執，包括之後通知失敗或取消；或正常返回，含沒有改變對局），在返回或往外丟之前執行 [onAdopted]。
     * 寫入被拒、[block] 丟錯或採用前取消時不執行。
     *
     * @param T 結果型別。
     * @param unavailableWrite 場地不可用時仍可寫入的操作。null 時場地不可用就被拒。
     * @param history 同 [GameRepository.updateGame]。
     * @param afterReleased 同 [GameRepository.updateGame]。
     * @param onAdopted 寫入被採用時執行。
     * @param block 根據目前的對局計算寫入的對局與結果。
     * @return [block] 的結果。
     */
    suspend fun <T> updateGame(
        unavailableWrite: UnavailableVenueWrite? = null,
        history: (Game?, Game?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
        afterReleased: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        onAdopted: () -> Unit = {},
        block: suspend (Game?) -> Pair<Game?, T>,
    ): T {
        val record = AdoptionRecord()
        current = record
        try {
            return repository.updateGame(
                gameId = venueId,
                history = history,
                afterReleased = afterReleased,
                held = proof,
                unavailableWrite = unavailableWrite,
                block = block,
            ).also { record.adopted = true }
        } finally {
            current = null
            if (record.adopted) onAdopted()
        }
    }

    /** 一筆寫入是否已被採用。 */
    private class AdoptionRecord {
        /** 已收到回執或寫入已正常返回。 */
        var adopted = false
    }
}

/**
 * 取得 [venueId] 的寫入一次，在持有期間執行 [block]，見 [HeldVenueWrite]。
 *
 * 回執收集在取得寫入之前套上：持有的證明只在取得它的協程內有效，持有期間不能再換協程情境。
 *
 * @param T 結果型別。
 * @param venueId 場地。
 * @param block 持有寫入時執行的作業。
 * @return [block] 的結果。
 */
internal suspend fun <T> GameRepository.holdingVenue(venueId: Uuid, block: suspend (HeldVenueWrite) -> T): T {
    var held: HeldVenueWrite? = null
    return collectingCommitReceipts(onReceipt = { receipt -> held?.onReceipt(receipt) }) {
        writeVenue(venueId) { proof -> block(HeldVenueWrite(proof, this).also { held = it }) }
    }
}
