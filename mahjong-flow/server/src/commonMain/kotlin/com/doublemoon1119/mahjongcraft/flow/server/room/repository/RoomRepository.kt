package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import kotlin.uuid.Uuid

/**
 * 房間權威資料存取介面。
 *
 * 負責在伺服器端管理 [Room] 領域模型的持久化或狀態緩存。
 */
interface RoomRepository {
    /**
     * 根據唯一的識別碼獲取房間實例。
     *
     * @param id 房間的 Uuid。
     * @return 找到的 [Room] 實例，若不存在則回傳 null。
     */
    suspend fun getRoom(id: Uuid): Room?

    /**
     * 不等待鎖地讀取目前已發布的房間，供其他 repository 在自己的鎖內確認來源仍有效。
     *
     * @param id 房間的 Uuid。
     * @return 已發布的 [Room] 實例，不存在時為 null。
     */
    fun getPublishedRoom(id: Uuid): Room?

    /**
     * 不等待鎖地從同一份已發布狀態讀出場地的房間與對局，用途同 [getPublishedRoom]。需要同時判斷房間與對局時使用，避免兩次讀取之間有交易提交。
     *
     * @param venueId 場地的 Uuid。
     * @return 場地目前的房間與對局參與者。
     */
    fun getPublishedVenue(venueId: Uuid): PublishedVenue

    /**
     * 儲存或更新房間資訊。
     *
     * @param room 要存入的房間實例。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     */
    @RawAuthoritativeWrite
    suspend fun setRoom(room: Room, held: VenueWriteProof? = null)

    /**
     * 移除指定的房間。
     *
     * @param id 要移除的房間 Uuid。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     */
    @RawAuthoritativeWrite
    suspend fun removeRoom(id: Uuid, held: VenueWriteProof? = null)

    /**
     * 以原子方式讀取並更新指定房間，確保「讀取現況、驗證業務規則、寫回」整個流程不被其他並發呼叫插入。
     *
     * 用於取代「先 [getRoom] 再 [setRoom]」的寫法，避免多個請求同時操作同一房間時，
     * 因各自持有過期的讀取結果而覆蓋彼此的變更（check-then-act 競態條件）。
     *
     * @param T 呼叫端自訂的回傳型別，通常用於攜帶驗證結果（如 [Outcome]）。
     * @param id 欲更新的房間 Uuid。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     * @param block 根據目前的房間狀態（不存在時為 null）計算「欲寫入的新狀態」與「回傳給呼叫端的結果」。
     *              回傳的房間為 null 時代表該房間應被移除。若無需變更，回傳原本傳入的房間即可（等同無操作）。
     * @return [block] 計算出的結果。
     */
    @RawAuthoritativeWrite
    suspend fun <T> update(id: Uuid, held: VenueWriteProof? = null, block: suspend (Room?) -> Pair<Room?, T>): T
}
