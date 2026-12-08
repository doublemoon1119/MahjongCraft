package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.AABB
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

/**
 * 判斷桌子是否仍有待執行的呈現工作、阻塞操作的時間軸或實體動畫。
 *
 * - 待執行工作以 [beginPending] 的標記追蹤，避免實體尚未生成時誤判為不忙碌。標記屬於一場對局，只有場次等於場地目前那一場的
 *   標記才讓桌子忙碌：舊場的工作在換場後不影響新場，第一次開局在提交前取得的預約等對局提交後才生效。
 * - 動畫開始後，依桌子與實體保存的狀態判斷。
 * - 獲准不阻塞整桌的中途和牌動畫不計入。
 * - 查詢世界與實體的 [isBusy]、[isPresentingContinuingWin] 必須在伺服器主執行緒呼叫。
 *
 * @property serverHolder 目前伺服器與世界的查詢來源。
 * @property tableLocationRegistry 將桌子識別碼對應到最後已知位置。
 * @property matchLookup 查詢場地目前的場次。
 */
class TablePresentationBusyTracker(
    private val serverHolder: ServerHolder,
    private val tableLocationRegistry: TableLocationRegistry,
    private val matchLookup: PresentationMatchLookup,
) {
    /** 依牌桌保存尚未完成的唯一 lease ID 與它的場次和工作名稱。 */
    private val pendingLeasesByTable: ConcurrentHashMap<Uuid, ConcurrentHashMap<Long, PendingToken>> = ConcurrentHashMap()

    /** 跨 server session 單調遞增，避免舊 lease 遲到完成時命中新 session 的 ID。 */
    private val nextLeaseId = AtomicLong()

    /**
     * 建立一張屬於單一非同步呈現工作的 lease。
     *
     * @param tableId 需要暫時標記忙碌的牌桌識別碼。
     * @param matchId 這份工作所屬的場次。
     * @param operation 供診斷使用的工作名稱。
     * @return 完成時只會移除自己 token 的 lease。
     */
    fun beginPending(tableId: Uuid, matchId: Uuid, operation: String): PendingLease {
        val leaseId = nextLeaseId.incrementAndGet()
        // 與完成時移除最後一張 token 在同一個 key 上互斥，不會加進已經從表中移除的集合。
        pendingLeasesByTable.compute(tableId) { _, tokens -> (tokens ?: ConcurrentHashMap()).apply { put(leaseId, PendingToken(matchId, operation)) } }
        return PendingLease(tableId, leaseId, operation)
    }

    /** 清除目前所有牌桌的 pending token。既有 lease 之後完成時不會影響新 lease。 */
    fun clearAll() {
        pendingLeasesByTable.clear()
    }

    /**
     * 清除指定桌子上屬於 [matchId] 的待執行 lease。其他場次與其他桌子的呈現工作不受影響。
     *
     * @param tableId 桌子。
     * @param matchId 要清除的場次。
     */
    fun clear(tableId: Uuid, matchId: Uuid) {
        pendingLeasesByTable.computeIfPresent(tableId) { _, tokens ->
            tokens.values.removeIf { it.matchId == matchId }
            tokens.takeIf { it.isNotEmpty() }
        }
    }

    /**
     * 一張只可完成一次的非同步呈現工作 lease。
     *
     * @property tableId lease 所屬桌子。
     * @property leaseId 此 tracker 配發的唯一 token。
     * @property operation 建立此 lease 時提供的診斷工作名稱。
     */
    inner class PendingLease internal constructor(
        private val tableId: Uuid,
        internal val leaseId: Long,
        val operation: String,
    ) {
        /** 防止同一 lease 重複完成時再次存取 tracker。 */
        private val completed = AtomicBoolean(false)

        /** 完成此 lease。重複呼叫不會影響其他工作的 token。 */
        fun complete() {
            if (!completed.compareAndSet(false, true)) return
            pendingLeasesByTable.computeIfPresent(tableId) { _, tokens ->
                tokens.remove(leaseId)
                if (tokens.isEmpty()) null else tokens
            }
        }
    }

    /**
     * 列出桌子上尚未完成的 lease 的工作名稱，不分場次。供開發工具觀察。
     *
     * @param tableId 要查詢的桌子。
     * @return 工作名稱，同名的工作各列一次。沒有時為空。
     */
    fun pendingOperations(tableId: Uuid): List<String> = pendingLeasesByTable[tableId]?.values?.map { it.operation }.orEmpty()

    /**
     * 在伺服器主執行緒查詢整桌是否仍被呈現工作或動畫占用。
     *
     * @param tableId 要查詢的桌子。
     * @param excluding 不算的 lease。null 時每張都算。
     * @return 有屬於目前場次的待執行工作（[excluding] 除外）、有效整桌時間軸或阻塞實體動畫時為 true。找不到世界且沒有這類工作時為 false。
     */
    fun isBusy(tableId: Uuid, excluding: PendingLease? = null): Boolean {
        val currentMatchId = matchLookup.currentGame(tableId)?.matchId
        val pending = pendingLeasesByTable[tableId]?.entries?.any { (leaseId, token) -> leaseId != excluding?.leaseId && token.matchId == currentMatchId }
        if (currentMatchId != null && pending == true) return true
        val location = tableLocationRegistry.get(tableId)?.location ?: return false
        val world = resolveWorld(location) ?: return false
        val controllerPos = BlockPos(location.x, location.y, location.z)
        if (MahjongTableLookup.find(world, controllerPos, tableId)?.state?.isPresenting(world.gameTime) == true) return true
        val searchBox = AABB(controllerPos).inflate(TABLE_SEARCH_HORIZONTAL, TABLE_SEARCH_VERTICAL, TABLE_SEARCH_HORIZONTAL)
        // 用 blocksTableBusy 而不是直接看 isAnimating：中途胡牌會在已完成玩家的真實牌上排入理牌、
        // 倒牌、隱形、恢復顯示與蓋牌動畫，那些動畫持有「不阻塞全桌」的 lease，不該擋住其他仍在本局
        // 中的玩家（見 MahjongTileEntity.nonBlockingPresentationUntilGameTime）。沒有 lease 的動畫
        // （發牌、摸牌、捨牌等）一律讓整桌忙碌。
        val tileAnimating = world.getEntitiesOfClass(MahjongTileEntity::class.java, searchBox) { tile ->
            tile.managedTableId == tableId && tile.blocksTableBusy(world.gameTime)
        }.isNotEmpty()
        if (tileAnimating) return true
        val diceAnimating = world.getEntitiesOfClass(MahjongDiceEntity::class.java, searchBox) { dice ->
            dice.managedTableId == tableId && dice.isAnimating
        }.isNotEmpty()
        if (diceAnimating) return true
        return world.getEntitiesOfClass(DiceRollPresentationEntity::class.java, searchBox) { stage ->
            stage.managedTableId == tableId && world.gameTime < stage.endGameTime
        }.isNotEmpty()
    }

    /**
     * [tableId] 是否仍在播放中途胡牌演出。
     *
     * 刻意只看 [MahjongTableControllerState.continuingWinPresentationBusyUntilGameTime] 這條獨立時間軸，
     * 完全不看 [isBusy] 會看的實體動畫與整桌時間軸——中途胡牌演出的用意就是「不擋其他人繼續打」，
     * 只用來讓本局延後換局。
     *
     * @param tableId 要查詢的桌子。
     * @return 對應桌子的中途和牌時間軸尚未結束時為 true。找不到桌子或世界時為 false。
     */
    fun isPresentingContinuingWin(tableId: Uuid): Boolean {
        val location = tableLocationRegistry.get(tableId)?.location ?: return false
        val world = resolveWorld(location) ?: return false
        val table = MahjongTableLookup.find(world, BlockPos(location.x, location.y, location.z), tableId)
        return table?.state?.isPresentingContinuingWin(world.gameTime) == true
    }

    /**
     * 依桌子位置查詢目前伺服器的世界。
     *
     * @param location 提供維度識別碼的桌子位置。
     * @return 對應世界。維度識別碼無效、沒有伺服器或世界不存在時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return serverHolder.current()?.getLevel(worldKey)
    }

    /** 查詢桌子周圍受管理實體的範圍。 */
    private companion object {
        /** controller 周圍查詢管理中 entity 的水平半徑，跟各 presenter 既有查詢半徑一致。 */
        const val TABLE_SEARCH_HORIZONTAL: Double = 2.0

        /** controller 周圍查詢管理中 entity 的垂直半徑，跟各 presenter 既有查詢半徑一致。 */
        const val TABLE_SEARCH_VERTICAL: Double = 2.0
    }

    /**
     * 一張未完成的 lease。
     *
     * @property matchId lease 所屬的場次。
     * @property operation 建立 lease 時提供的工作名稱。
     */
    private data class PendingToken(val matchId: Uuid, val operation: String)
}
