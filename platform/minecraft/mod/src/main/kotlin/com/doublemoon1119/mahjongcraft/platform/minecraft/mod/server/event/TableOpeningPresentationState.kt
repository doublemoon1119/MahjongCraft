package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallPresentation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

/**
 * 每張桌子開局呈現途中的暫存資料。
 *
 * - 開局依序發布牌牆、擲骰與發牌三段，各段在主執行緒依發布順序註冊。牌牆段在註冊時記錄本批資料，
 *   擲骰與發牌在自己的註冊段捕捉牌牆落地時長與牌牆開始時間的等待結果，之後不再按桌子重讀。
 * - 開門在發牌工作完成後，由發牌工作取出牌牆段留下的開門資料播出。
 * - 開始時間在牌牆成功建立後才交付。失敗或清理會取消等待，不自行猜測起點。
 * - 只保存識別碼、呈現資料與開始時間的等待結果，不碰世界、entity 或 scheduler。
 * - 註冊在主執行緒，開門資料與開始時間由主執行緒上的開局工作寫入，仍以 [ConcurrentHashMap] 保存，讓清理可從任何執行緒進行。
 */
internal class TableOpeningPresentationState {
    /** 每張桌子最近一次牌牆生成掉落動畫的總時長（ticks）。 */
    private val wallDropTicksByTable = ConcurrentHashMap<Uuid, Int>()

    /** 等待初次發牌與各座位翻牌完成後使用的本局開門資料。 */
    private val pendingWallOpeningByTable = ConcurrentHashMap<Uuid, MahjongTileWallPresentation>()

    /** 提供每次新開局呈現使用的單調序號，避免平台自行猜測局數或本場數的上限。 */
    private val nextOpeningSequence = AtomicLong()

    /** 每張桌子目前開局批次中，各輪擲骰實際使用的穩定序號。 */
    private val openingRollSequenceByTable = ConcurrentHashMap<Uuid, ConcurrentHashMap<Int, Long>>()

    /** 每張桌子本批牌牆動畫開始時間的等待結果，成功建立牌牆後才完成。 */
    private val wallStartGameTimeByTable = ConcurrentHashMap<Uuid, CompletableDeferred<Long>>()

    /**
     * 開始新一局的牌牆：記錄本局的動畫時長，並丟棄上一局尚未播出的開門資料。
     *
     * 每局覆寫上一局的資料。多個欄位分別更新，不構成跨欄位的原子快照。
     *
     * @param gameId 桌子／對局識別碼。
     * @param wallDropTicks 牌牆掉落動畫時長。
     * @param isNewOpening 是否建立新的開局呈現序號。
     */
    fun beginWall(
        gameId: Uuid,
        wallDropTicks: Int,
        isNewOpening: Boolean = true,
    ) {
        pendingWallOpeningByTable.remove(gameId)
        wallDropTicksByTable[gameId] = wallDropTicks
        if (isNewOpening) {
            openingRollSequenceByTable[gameId] = ConcurrentHashMap()
            wallStartGameTimeByTable.put(gameId, CompletableDeferred())?.cancel()
        }
    }

    /** 記錄本批牌牆動畫實際開始的世界 tick，供後續階段共用同一時間線錨點。 */
    fun markWallStarted(gameId: Uuid, worldTime: Long) {
        wallStartGameTimeByTable[gameId]?.complete(worldTime)
    }

    /**
     * 取得本批牌牆開始時間的等待結果，讓後續階段在註冊時捕捉同一批，之後不再按桌子重讀。等待期間該批被清除、取代或伺服器停止時，
     * 等待以 [CancellationException] 結束。
     *
     * @param gameId 桌子／對局識別碼。
     * @return 本批開始時間的等待結果。這張桌子沒有記錄新開局的牌牆時為 null，例如沒有實體牌牆的開局。
     */
    fun wallStart(gameId: Uuid): Deferred<Long>? = wallStartGameTimeByTable[gameId]

    /**
     * 牌牆已成功生成且本局要播開門：保留開門資料，供發牌與各座位翻牌完成後使用。
     *
     * @param gameId 桌子／對局識別碼。
     * @param presentation 已成功呈現的牌牆及開門資料。
     */
    fun armOpening(gameId: Uuid, presentation: MahjongTileWallPresentation) {
        pendingWallOpeningByTable[gameId] = presentation
    }

    /**
     * 牌牆呈現沒有成立：本局不播開門。
     *
     * @param gameId 桌子／對局識別碼。
     */
    fun cancelOpening(gameId: Uuid) {
        pendingWallOpeningByTable.remove(gameId)
    }

    /**
     * 取出並消費本局的開門資料。沒有要播開門時為 `null`。開門一局只播一次。
     *
     * @param gameId 桌子／對局識別碼。
     * @return 待播放的開門資料，或沒有資料時的 null。
     */
    fun consumeOpening(gameId: Uuid): MahjongTileWallPresentation? = pendingWallOpeningByTable.remove(gameId)

    /**
     * 牌牆生成掉落動畫的總時長（ticks），供擲骰與發牌把自己的動畫延後到牌牆完全落地。
     *
     * 沒有紀錄時為 `0`——例如規則沒有牌牆，或呼叫端沒有先發布牌牆結構。那種情況下動畫不需要延後。
     *
     * @param gameId 桌子／對局識別碼。
     * @return 記錄的掉落動畫時長，沒有資料時為 0。
     */
    fun wallDropTicks(gameId: Uuid): Int = wallDropTicksByTable[gameId] ?: 0

    /**
     * 取得本局擲骰的穩定呈現序號。
     *
     * @param gameId 桌子／對局識別碼。
     * @param rollIndex 本局擲骰程序中的零基底輪次。
     * @return 同桌本批次內唯一且穩定的序號。沒有新開局批次時為 null。
     */
    fun openingRollSequence(gameId: Uuid, rollIndex: Int): Long? = openingRollSequenceByTable[gameId]?.computeIfAbsent(rollIndex) {
        nextOpeningSequence.getAndIncrement()
    }

    /**
     * 丟棄這張桌子全部的開局暫存資料。
     *
     * @param gameId 桌子／對局識別碼。
     */
    fun clear(gameId: Uuid) {
        pendingWallOpeningByTable.remove(gameId)
        wallDropTicksByTable.remove(gameId)
        openingRollSequenceByTable.remove(gameId)
        wallStartGameTimeByTable.remove(gameId)?.cancel(CancellationException("Opening presentation was cleared"))
    }

    /** 清除伺服器停止時所有桌子的開局暫存資料。 */
    fun clearAll() {
        pendingWallOpeningByTable.clear()
        wallDropTicksByTable.clear()
        openingRollSequenceByTable.clear()
        wallStartGameTimeByTable.values.forEach { it.cancel(CancellationException("Opening session stopped")) }
        wallStartGameTimeByTable.clear()
    }
}
