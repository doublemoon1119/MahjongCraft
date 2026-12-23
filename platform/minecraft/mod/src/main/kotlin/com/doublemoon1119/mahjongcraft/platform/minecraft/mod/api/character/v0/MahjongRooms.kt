package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableInteractionReach
import net.minecraft.world.entity.Entity
import java.util.concurrent.atomic.AtomicReference

/**
 * 讓已登記的實體找座位、坐下與回座的伺服器端功能，不提供客戶端封包或全服房間目錄。
 *
 * - 必須在伺服器主執行緒呼叫，不載入區塊。
 * - 一般流程：以 [findVacancies] 找席位，實體自己走過去，再以 [trySit] 坐下；坐下後由 MahjongCraft 的定期掃描加入房間。
 * - 路徑搜尋與工作範圍由整合者處理，結果不得轉送給未授權的客戶端。
 */
object MahjongRooms {
    /** 目前 session 的查詢登記。不對第三方公開生命週期操作。 */
    private val current = AtomicReference<Registration?>(null)

    /** 判斷實體所在的存檔是否接受這次查詢（就緒）。MahjongCraft 初始化時提供；初始化前一律不接受。 */
    @Volatile
    private var admission: (Entity) -> Boolean = { false }

    /** [findVacancies] 最遠的搜尋距離，單位為格，計算到桌子範圍最近的一點。 */
    const val MAX_SEARCH_DISTANCE: Double = 32.0

    /**
     * 從實體當下位置查詢附近可加入的等待房間，席位由近到遠排列。
     *
     * 查詢不移動實體，也不保留席位。框架另限制距離、數量及頻率。實體所在的存檔未就緒、未安裝查詢、不符合資格、受頻率限制或沒有空席時，都回傳空清單。
     * 結果只代表當下可用，到達及入座時仍須重新驗證。
     *
     * @param entity 已載入、已登記且由整合者確認有控制／工作授權的實體。
     * @param maximumDistance 搜尋距離，預設為不必走動就能碰到桌子的距離。超過 [MAX_SEARCH_DISTANCE] 時以它為準。
     * @return 此實體可加入的有界席位清單，沒有時不洩漏其他房間存在。
     */
    fun findVacancies(entity: Entity, maximumDistance: Double = TableInteractionReach.SURVIVAL): List<RoomVacancy> {
        if (!admission(entity)) return emptyList()
        return current.get()?.access?.findVacancies(entity, maximumDistance).orEmpty()
    }

    /**
     * 查詢實體目前參加的房間或對局，例如離座後找回自己的座位，或坐下後確認是否已加入。
     *
     * @param entity 要查詢的實體。
     * @return 參加狀態。沒有參加，或實體所在的存檔未就緒時為 null。
     */
    fun findMembership(entity: Entity): RoomMembership? = if (admission(entity)) current.get()?.access?.findMembership(entity) else null

    /**
     * 讓實體坐上席位的家具，並重新確認桌子、家具、距離，以及實體目前能不能使用這個席位。
     *
     * - 實體要在桌子旁邊，也就是 [findVacancies] 預設距離內；太遠時不坐下，也不會把它傳送過去。
     * - 等人的房間要有它或仍接受它加入；對局中只能坐它自己的席位。
     * - 只坐下，不加入房間；席位上沒有家具、被占用，或實體正在騎乘其他東西時不坐下。
     *
     * @param entity 已載入、已登記且由整合者確認有控制／工作授權的實體。
     * @param seat [RoomVacancy.seat] 或 [RoomMembership.seat]。
     * @return 坐下後，或原本就坐在這個席位時為 true。
     */
    fun trySit(entity: Entity, seat: SeatRequest): Boolean = admission(entity) && current.get()?.access?.trySit(entity, seat) == true

    /**
     * 由 MahjongCraft 初始化時提供存檔的准入判斷。
     *
     * @param admits 實體所在的存檔接受查詢時回傳 `true`。
     */
    @JvmSynthetic
    internal fun installAdmission(admits: (Entity) -> Boolean) {
        admission = admits
    }

    /**
     * 安裝目前 session 的查詢入口，取代之前的登記。
     *
     * @param access 目前 session 的實作。
     * @return 這次的登記，解除時傳給 [uninstall]。
     */
    @JvmSynthetic
    internal fun install(access: MahjongRoomAccess): Registration = Registration(access).also(current::set)

    /**
     * 只在目前的登記仍是 [registration] 時解除它；之後安裝的登記不受影響。可從任何執行緒呼叫。
     *
     * @param registration [install] 回傳的登記。
     */
    @JvmSynthetic
    internal fun uninstall(registration: Registration) {
        current.compareAndSet(registration, null)
    }

    /**
     * 一個 session 的查詢實作，也是解除時的登記身分。
     *
     * @property access 房間服務。
     */
    internal class Registration(val access: MahjongRoomAccess)
}
