package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableInteractionReach
import net.minecraft.world.entity.Entity
import java.util.concurrent.atomic.AtomicReference

/**
 * 已登記實體的伺服器端空席查詢，不提供客戶端封包或全服房間目錄。
 * 必須在伺服器主執行緒呼叫。不載入區塊、不移動實體、不保留席位。
 * 路徑搜尋與工作範圍由整合者處理，結果不得轉送給未授權的客戶端。
 */
object MahjongRooms {
    /** 目前 session 的查詢登記。不對第三方公開生命週期操作。 */
    private val current = AtomicReference<Registration?>(null)

    /** 判斷實體所在的存檔是否接受這次查詢（就緒）。MahjongCraft 初始化時提供；初始化前一律不接受。 */
    @Volatile
    private var admission: (Entity) -> Boolean = { false }

    /**
     * 從實體當下位置查詢附近可加入的等待房間。
     *
     * 框架另限制距離、數量及頻率。實體所在的存檔未就緒、未安裝查詢、不符合資格、受頻率限制或沒有空席時，都回傳空清單。
     * 結果只代表當下可用，到達及入座時仍須重新驗證。
     *
     * @param entity 已載入、已登記且由整合者確認有控制／工作授權的實體。
     * @param maximumDistance 呼叫端要求的更小範圍。超過框架上限不會增加搜尋範圍。
     * @return 此實體可加入的有界席位清單，沒有時不洩漏其他房間存在。
     */
    fun findVacancies(entity: Entity, maximumDistance: Double = TableInteractionReach.SURVIVAL): List<RoomVacancy> {
        if (!admission(entity)) return emptyList()
        return current.get()?.handler?.invoke(entity, maximumDistance).orEmpty()
    }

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
     * @param handler 目前 session 的實作。
     * @return 這次的登記，解除時傳給 [uninstall]。
     */
    @JvmSynthetic
    internal fun install(handler: (Entity, Double) -> List<RoomVacancy>): Registration = Registration(handler).also(current::set)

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
     * @property handler 查詢實作。
     */
    internal class Registration(val handler: (Entity, Double) -> List<RoomVacancy>)
}
