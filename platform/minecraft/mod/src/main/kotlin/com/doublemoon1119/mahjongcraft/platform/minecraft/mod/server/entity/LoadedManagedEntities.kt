@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.MatchOwnedTableProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 一個存檔所有維度中載入中的受管理實體，在擁有者可能改變時立即請它們重新判斷，不等實體自己的 tick。
 * 所在區塊被追蹤但沒有 tick 的實體也因此會被移除。
 *
 * - 受管理實體：[RecheckedManagedEntity]，以及只實作 [MatchOwnedTableProp] 的桌面物件（以 [MatchOwnedTableProp.isOwnerGone] 判斷）。
 * - 登記：實體加入世界時（包括執行期就緒之前的載入）；權威資料可用、[startSession] 時再對所有已載入維度的全部實體補登記一次。
 *   移出世界時只移除那個實例。
 * - 重新判斷，都在伺服器主執行緒、讀當下已發布的狀態：
 *   - [startSession] 之後：全部判斷一次。
 *   - 實體加入世界、開始被玩家追蹤：那個實體。
 *   - 已發布狀態中場地的目前場次或房間改變、表演識別碼或正式投擲被作廢：那個場地的實體。
 *   - 都是先排定，在執行期接收一般入口之後的 tick 結束時執行；啟動當下執行期還沒就緒，擁有者判斷不出結果。
 *     所以過期實體最晚在發生之後的下一個 tick 結束時移除。
 * - 涵蓋被追蹤的實體：所在區段隱藏的實體不在世界的實體清單中，區段變為可見時以加入世界登記並判斷。
 * - 權威資料無法讀取時沒有 session，不做任何判斷，實體保留到能判斷為止。
 *
 * @property store 權威狀態。
 * @property presentations 各張桌子的表演識別碼。
 * @property diceRolls 仍有效的投擲。
 * @property activations 場地目前的重建標記。
 */
class LoadedManagedEntities(
    private val store: AuthoritativeStateStore,
    private val presentations: ActiveTablePresentations,
    private val diceRolls: ActiveDiceRolls,
    private val activations: TableActivations,
) {
    /** 登記中的實體與待判斷的工作。 */
    private val rechecks = LoadedEntityRechecks(venueOf = ::venueOf, isRemoved = Entity::isRemoved, recheck = ::recheck, onFailure = ::reportFailure)

    /** 記錄判斷失敗的實體。 */
    private val logger = mahjongCraftLogger(LoadedManagedEntities::class)

    /** 已發布狀態中各場地的擁有者。 */
    private val owners = PublishedVenueOwners()

    /** 權威資料可用、已開始判斷。 */
    private var started = false

    /** 登記中的實體數。 */
    val loadedCount: Int get() = rechecks.size

    /**
     * 登記實體加入、移出、開始被追蹤與 tick 結束的處理。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        // 登記只記下實例，執行期就緒之前載入的也收。
        val collect = events.withEntryKind(WorldEntryKind.COLLECT)
        collect.onEntityLoad { entity, _ ->
            if (isManaged(entity)) {
                rechecks.register(entity)
                rechecks.markEntity(entity)
            }
        }
        collect.onEntityUnload { entity, _ -> rechecks.unregister(entity) }
        events.onStartTracking { entity, _ -> rechecks.markEntity(entity) }
        events.onServerTickEnd { onTickEnd() }
    }

    /**
     * 權威資料可用時開始：補登記所有已載入維度的受管理實體，並排定全部判斷一次。
     *
     * @param server 目前的伺服器。
     */
    fun startSession(server: MinecraftServer) {
        server.allLevels.forEach { level -> level.allEntities.forEach { entity -> if (isManaged(entity)) rechecks.register(entity) } }
        owners.reset(store.state.value)
        presentations.drainRetiredVenues()
        diceRolls.drainRetiredVenues()
        started = true
        rechecks.markAll()
    }

    /**
     * 立即重新判斷場地上登記中的實體，例如對局移除之後；不屬於場地目前場次的實體移除。其他場地與已排定的工作
     * 留到 tick 結束。開始判斷之前不做任何事。
     *
     * @param venueId 場地。
     */
    fun recheckVenue(venueId: Uuid) {
        if (!started) return
        rechecks.runVenue(venueId)
    }

    /**
     * 記錄一個實體判斷失敗。
     *
     * @param entity 判斷失敗的實體。
     * @param cause 失敗原因。
     */
    private fun reportFailure(entity: Entity, cause: Exception) {
        logger.warn("Failed to recheck managed entity {} at venue {}", entity.uuid, venueOf(entity), cause)
    }

    /** tick 結束時找出擁有者改變的場地，執行所有待判斷的工作。 */
    private fun onTickEnd() {
        if (!started) return
        rechecks.markVenues(owners.changedSince(store.state.value))
        rechecks.markVenues(presentations.drainRetiredVenues())
        rechecks.markVenues(diceRolls.drainRetiredVenues())
        rechecks.run()
    }

    /**
     * 是否是受管理的實體。
     *
     * @param entity 實體。
     * @return 受管理時為 true。
     */
    private fun isManaged(entity: Entity): Boolean = entity is RecheckedManagedEntity || entity is MatchOwnedTableProp

    /**
     * 實體目前的所屬場地。
     *
     * @param entity 登記中的實體。
     * @return 所屬場地。不受管理或沒有指派時為 null。
     */
    private fun venueOf(entity: Entity): Uuid? = managedVenueOf(entity)

    /**
     * 重新判斷一個實體。
     *
     * @param entity 登記中、還在世界裡的實體。
     */
    private fun recheck(entity: Entity) {
        val level = entity.level() as? ServerLevel ?: return
        if (!belongsToCurrentActivation(entity)) {
            entity.discard()
            return
        }
        when (entity) {
            is RecheckedManagedEntity -> entity.recheckManagement(level)
            is MatchOwnedTableProp -> if (MatchOwnedTableProp.isOwnerGone(level, entity)) entity.discard()
        }
    }

    /**
     * 實體是否屬於場地目前這次重建，見 [TableActivations.stamp]。
     *
     * - 沒有所屬場地的實體不受影響。
     * - 展示桌的預覽沒有桌子也不會重建，不受影響；預覽結束後由表演本身的檢查移除，見 [ActiveTablePresentations.isPreview]。
     * - 場地不可用（桌子不見了或還沒重建）時不屬於。
     * - 經 [EntitySpawnGateway] 生成的實體在生成時就蓋上標記（重建期間是那次重建的標記）。沒有標記的實體（例如開發工具直接加入
     *   世界的）蓋上目前的標記，屬於。
     * - 有標記的實體只在標記與目前的相同時屬於，例如重建之前或上一次執行期保存、之後才載入的實體不屬於。
     *
     * @param entity 受管理的實體。
     * @return 屬於時為 true。
     */
    private fun belongsToCurrentActivation(entity: Entity): Boolean {
        val venueId = venueOf(entity) ?: return true
        if (presentations.isPreview(venueId)) return true
        val current = activations.stamp(venueId) ?: return false
        val stamps = entity.tags.filter { it.startsWith(TableActivations.STAMP_PREFIX) }
        if (stamps.isEmpty()) {
            entity.addTag(current)
            return true
        }
        return stamps.singleOrNull() == current
    }
}

/**
 * 受管理實體的所屬場地。
 *
 * @param entity 實體。
 * @return 所屬場地。不受管理或沒有指派時為 null。
 */
internal fun managedVenueOf(entity: Entity): Uuid? = when (entity) {
    is RecheckedManagedEntity -> entity.managedTableId
    is MatchOwnedTableProp -> entity.managedTableId
    else -> null
}
