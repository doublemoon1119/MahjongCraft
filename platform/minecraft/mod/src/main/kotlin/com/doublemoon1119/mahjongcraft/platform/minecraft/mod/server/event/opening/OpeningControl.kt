package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresentation
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.uuid.Uuid

/**
 * 一個場地上一個開局（場次 + 開局世代 + 局）的呈現控制：座位、牌牆、擲骰、發牌各項目之間的依賴結果與共用資料。
 *
 * - 由 [OpeningControls.joinOrInstall] 建立，之後的項目只以確切的開局查詢。
 * - 依賴結果各自只完成一次；項目沒有完成的結果由它的結算補完，所以等待者一定會醒來。
 * - 標示「控制鎖」的欄位只在 [OpeningControls] 的鎖內讀寫。
 *
 * @property venueId 場地。
 * @property matchId 開局所屬場次。
 * @property openingGeneration 開局世代。
 * @property roundSerial 開局的局（`TableState.roundSerial`）。同一場換局時開局世代不變，以它區分各局的開局。
 * @property controlId 在 session 內唯一的識別碼，用於這個開局的桌中央預約。
 */
internal class OpeningControl(
    val venueId: Uuid,
    val matchId: Uuid,
    val openingGeneration: Long,
    val roundSerial: Int,
    val controlId: Long,
) {
    /** 座位項目的結果。這個開局沒有座位項目時，牌牆開始時完成為 [SeatOutcome.None]。 */
    val seat = CompletableDeferred<SeatOutcome>()

    /** 牌牆項目的結果。 */
    val wall = CompletableDeferred<WallOutcome>()

    /** 擲骰結果，以比較並交換只設定一次。發牌計算延遲時讀取一次。 */
    val dice = AtomicReference<DiceOutcome?>()

    /** 牌牆落地動畫的 tick 數，由牌牆開始時記錄。 */
    @Volatile
    var wallDropTicks: Int = 0

    /** 實體牌牆呈現成功時保留的開門資料，由發牌在翻牌後銜接開門。 */
    @Volatile
    var wallOpening: MahjongTileWallPresentation? = null

    /** 各次擲骰的呈現序號，同一次擲骰在重試時沿用同一個序號。 */
    val rollSequences = ConcurrentHashMap<Int, Long>()

    /** 座位項目已被接受。只在控制鎖內寫入。 */
    @Volatile
    var seatAdmitted: Boolean = false

    /** 牌牆項目已被接受。只在控制鎖內寫入。 */
    @Volatile
    var wallAdmitted: Boolean = false

    /** 擲骰項目已被接受。只在控制鎖內寫入。 */
    @Volatile
    var diceAdmitted: Boolean = false

    /** 發牌項目已被接受。只在控制鎖內寫入。 */
    @Volatile
    var dealAdmitted: Boolean = false

    /** 已被同一場地的下一個開局取代（控制鎖）。 */
    var superseded: Boolean = false

    /** 已退休（控制鎖），見 [OpeningControls.retire]。退休的控制留在場地上，讓下一個開局繼承它沒有完成的義務。 */
    var invalidated: Boolean = false

    /** 一次性重設已完成，繼承的義務都已履行。只在控制鎖內寫入。 */
    @Volatile
    var resetDone: Boolean = false

    /** 這個控制自己發布、尚未釋放的資源（控制鎖）。 */
    val ownResources = mutableListOf<RetirementObligation>()

    /** 從前一個控制繼承或換場時記下、尚未履行的義務（控制鎖）。 */
    val inherited = mutableListOf<RetirementObligation>()

    /** 牌牆交給擲骰的桌中央預約（控制鎖）。 */
    var reservation: ReservationSlot = ReservationSlot.Empty

    /**
     * 判斷這個控制是否屬於指定的開局。
     *
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 局。
     * @return 三者都相同時為 true。
     */
    fun isOpening(matchId: Uuid, openingGeneration: Long, roundSerial: Int): Boolean = this.matchId == matchId && this.openingGeneration == openingGeneration && this.roundSerial == roundSerial

    /** 目前的發牌屏障：最近被認領的發牌項目完成時完成（控制鎖）。 */
    var dealBarrier: CompletableDeferred<Unit>? = null

    /** 擲骰項目擺出骰子之前記下的每一次投擲，依投擲順序（控制鎖）。 */
    val rolledDice = mutableListOf<RolledDice>()
}

/**
 * 一次投擲擺出的骰子與結果舞台，供清除時以確切的識別碼移除。
 *
 * @property rollKey 投擲識別碼。
 * @property location 擺出時桌子所在的維度與位置。
 * @property entityIds 骰子與結果舞台的實體識別碼。
 */
internal data class RolledDice(
    val rollKey: Uuid,
    val location: TableLocation,
    val entityIds: List<Uuid>,
)

/** 牌牆交給擲骰的桌中央預約槽。 */
internal sealed interface ReservationSlot {
    /** 還沒有預約放入。 */
    data object Empty : ReservationSlot

    /**
     * 牌牆放入的預約，等擲骰結算時釋放。
     *
     * @property release 釋放這份預約的義務。
     */
    data class Filled(val release: RetirementObligation) : ReservationSlot

    /** 已關閉：之後放入的預約由放入者自己釋放。 */
    data object Closed : ReservationSlot
}
