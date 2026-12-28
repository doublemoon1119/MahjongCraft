package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.format.persistence.state.TableStateSnapshotPersistenceCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableSnapshotAdopter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 讀檔後桌子第一次登記時，判斷能否直接接手存檔中的桌面，而不是清掉重擺。只在伺服器主執行緒、持有場地寫入時呼叫。
 *
 * 讀檔得到桌面紀錄（[TableAdoptionCandidates]）的桌子，下列條件全部成立才接手：
 *
 * - 桌子在紀錄中的同一個位置（維度、座標與位置版本都相同），朝向也相同。
 * - 紀錄的保存名單（[TableAdoptionRecord.cohort]）中每個實體都已載入，屬於這張桌子，而且只帶紀錄裡的標記。
 *   還沒全部載入時等待（[TableAdoptionStep.Wait]），從第一次等待算起超過 [WAIT_LIMIT_TICKS] 個 tick 就改為重建。
 * - 桌上呈現的內容與場地目前的對局一致，見 [mismatch]；保存名單中屬於這一場的牌正好是存檔時擺放的那些牌，不多也不少，
 *   而且每張擺放的牌以它的實體 UUID 找到的牌實體，記的是同一張牌與同一張桌子。
 * - 判斷前等到桌子搜尋範圍內每個區塊的實體都已載入，與保存名單的實體一起最多等 [WAIT_LIMIT_TICKS]。
 *
 * 任一條件不成立時取出紀錄、捨棄存檔中的表演識別碼，由呼叫端照原本的方式重建。
 *
 * @property candidates 讀檔後還沒判斷的桌面紀錄。
 * @property presentations 各場次的表演識別碼。
 * @property matchLookup 場地目前的對局。
 * @property snapshotAdopter 接手後還原呈現紀錄。
 * @property tableStateCodec 桌況的保存格式。
 */
class TableAdoption(
    private val candidates: TableAdoptionCandidates,
    private val presentations: ActiveTablePresentations,
    private val matchLookup: PresentationMatchLookup,
    private val snapshotAdopter: TableSnapshotAdopter,
    private val tableStateCodec: TableStateSnapshotPersistenceCodec,
) {
    /** 記錄改為重建的原因。 */
    private val logger = mahjongCraftLogger(TableAdoption::class)

    /** 等待實體載入的桌子與開始等待的伺服器 tick。 */
    private val waitingSince = HashMap<Uuid, Int>()

    /** 清除等待中的桌子。伺服器 session 開始與結束時呼叫。 */
    fun reset() {
        waitingSince.clear()
    }

    /**
     * 判斷 [entry] 這張桌子能否接手存檔中的桌面。
     *
     * @param server 目前的伺服器。
     * @param world 桌子所在的世界。
     * @param entry 登記後的位置項目。
     * @param facing 桌子目前的朝向。
     * @return 下一步。
     */
    fun prepare(server: MinecraftServer, world: ServerLevel, entry: TableLocationEntry, facing: MahjongTableFacing): TableAdoptionStep {
        val tableId = entry.tableId
        val record = candidates.get(tableId) ?: return TableAdoptionStep.Rebuild(presented = null)
        if (record.entry.location != entry.location || record.entry.revision != entry.revision) return giveUp(tableId, "the table moved")
        if (record.facing != facing) return giveUp(tableId, "the table turned from ${record.facing} to $facing")
        val members = record.cohort.associateWith { world.getEntity(it.toJavaUuid()) }
        val areaLoaded = TableAdoptionCapture.entitiesLoaded(world, entry.location.toBlockPos())
        if (!areaLoaded || members.values.any { it == null }) {
            val since = waitingSince.getOrPut(tableId) { server.tickCount }
            if (server.tickCount - since < WAIT_LIMIT_TICKS) return TableAdoptionStep.Wait
            if (!areaLoaded) return giveUp(tableId, "the entities around the table did not load in time")
            val missing = members.filterValues { it == null }.keys
            return giveUp(tableId, "${missing.size} of ${members.size} saved entities did not load in time, for example ${missing.take(MISSING_EXAMPLES)}")
        }
        val loaded = members.values.filterNotNull()
        val changed = loaded.filterNot { managedVenueOf(it) == tableId && TableAdoptionCapture.activationStamps(it) == listOf(record.stamp) }
        if (changed.isNotEmpty()) return giveUp(tableId, "${changed.size} saved entities changed, for example ${changed.take(MISSING_EXAMPLES).map { it.type.descriptionId }}")
        val game = matchLookup.currentGame(tableId)
        val current = game?.let { tableStateCodec.encode(it.tableState) }
        val mismatch = mismatch(record.presented, game, current, record.cohort)
        if (mismatch != null) {
            val detail = if (mismatch == TABLE_STATE_DIFFERS) firstDifference(checkNotNull(record.presented).tableState, checkNotNull(current)) else ""
            return giveUp(tableId, "the saved table does not match the game: $mismatch$detail")
        }
        if (game != null) {
            val tiles = loaded.filterIsInstance<MahjongTileEntity>().filter { it.managedMatchId == game.matchId }.associateBy { it.uuid.toKotlinUuid() }
            val arranged = checkNotNull(record.presented?.arrangement).map { it.tileId }
            val unpaired = arranged.filterNot { tileId -> tiles[ManagedTileEntityIds.entityId(game.matchId, tileId)]?.let { it.logicalTileId == tileId && it.managedTableId == tableId } == true }
            if (unpaired.isNotEmpty() || tiles.size != arranged.size) {
                return giveUp(tableId, "the saved tiles do not pair with the arrangement: ${arranged.size} arranged, ${tiles.size} saved, ${unpaired.size} unpaired")
            }
        }
        return TableAdoptionStep.Adopt(record = record, game = game, members = loaded)
    }

    /**
     * 接手 [step] 判斷可接手的桌面：取出紀錄，移除範圍內不在保存名單的這張桌子的實體，保存名單的實體改蓋 [stamp]，
     * 讓存檔中的表演識別碼生效，並還原呈現紀錄。
     *
     * @param server 目前的伺服器。
     * @param world 桌子所在的世界。
     * @param pos 控制方塊位置。
     * @param step [prepare] 的結果。
     * @param stamp 這次重建的標記。
     * @throws IllegalStateException 還原呈現紀錄失敗時。
     */
    fun adopt(server: MinecraftServer, world: ServerLevel, pos: BlockPos, step: TableAdoptionStep.Adopt, stamp: String) {
        val tableId = step.record.entry.tableId
        candidates.take(tableId)
        waitingSince.remove(tableId)
        TableAdoptionCapture.entitiesNear(world, pos)
            .filter { managedVenueOf(it) == tableId && it.uuid.toKotlinUuid() !in step.record.cohort }
            .forEach(Entity::discard)
        step.members.forEach { entity ->
            TableAdoptionCapture.activationStamps(entity).forEach(entity::removeTag)
            entity.addTag(stamp)
        }
        presentations.adoptCandidate(tableId)
        step.game?.let { game ->
            val arrangement = checkNotNull(step.record.presented?.arrangement) { "A matching saved table has an arrangement" }.associateBy { it.tileId }
            check(snapshotAdopter.adopt(server, game, arrangement)) { "Could not restore the presented table of game ${game.id}" }
        }
        logger.info("Took over the saved entities of Mahjong table {}", tableId)
    }

    /**
     * 放棄接手：取出紀錄並捨棄存檔中的表演識別碼。
     *
     * @param tableId 桌子。
     * @param reason 原因，記錄用。
     * @return [TableAdoptionStep.Rebuild]。
     */
    private fun giveUp(tableId: Uuid, reason: String): TableAdoptionStep {
        val record = candidates.take(tableId)
        waitingSince.remove(tableId)
        presentations.dropCandidate(tableId)
        logger.info("Rebuilding Mahjong table {} instead of taking over its saved entities: {}", tableId, reason)
        return TableAdoptionStep.Rebuild(presented = record?.presented)
    }

    /** 等待上限與一致判斷。 */
    companion object {
        /** 等待保存名單的實體載入的上限。 */
        const val WAIT_LIMIT_TICKS: Int = 100

        /** 記錄放棄原因時列出的實體數量上限。 */
        private const val MISSING_EXAMPLES = 3

        /** [mismatch] 在桌況不同時的原因。 */
        internal const val TABLE_STATE_DIFFERS = "the table state differs"

        /** 記錄桌況差異時，第一個不同處前後各列出的字元數。 */
        private const val DIFFERENCE_CONTEXT = 80

        /**
         * 兩份桌況保存內容第一個不同處附近的片段，記錄用。
         *
         * @param saved 存檔中的桌況。
         * @param current 目前的桌況。
         * @return 片段。
         */
        private fun firstDifference(saved: String, current: String): String {
            val index = saved.indices.firstOrNull { it >= current.length || saved[it] != current[it] } ?: saved.length
            fun around(text: String) = text.substring((index - DIFFERENCE_CONTEXT).coerceAtLeast(0), (index + DIFFERENCE_CONTEXT).coerceAtMost(text.length))
            return " at character $index; saved …${around(saved)}…; current …${around(current)}…"
        }

        /**
         * 存檔時桌上呈現的內容與場地目前的對局不一致的原因。
         *
         * - 存檔時沒有對局：目前也沒有對局。
         * - 存檔時有對局：目前是同一場、同一開局，目前桌況以同一個保存格式寫出的內容與存檔中的完全相同，存檔時有擺放，
         *   而且每張擺放的牌的實體都在保存名單內。桌況以保存內容比較，不讀回物件比較：讀回的物件不一定與原本的物件相等。
         *
         * @param presented 存檔時桌上呈現的內容。
         * @param game 場地目前的對局。
         * @param currentTableState [game] 的桌況以保存格式寫出的內容。沒有對局時為 null。
         * @param cohort 保存名單。
         * @return 原因，例如 [TABLE_STATE_DIFFERS]。一致時為 null。
         */
        internal fun mismatch(presented: PresentedTableRecord?, game: Game?, currentTableState: String?, cohort: Set<Uuid>): String? = when {
            presented == null && game == null -> null
            presented == null -> "a game started after saving"
            game == null -> "the saved game is gone"
            presented.matchId != game.matchId -> "another match"
            presented.openingGeneration != game.openingGeneration -> "another opening"
            presented.tableState != currentTableState -> TABLE_STATE_DIFFERS
            presented.arrangement == null -> "no saved arrangement"
            presented.arrangement.any { tile: ArrangedTile -> ManagedTileEntityIds.entityId(game.matchId, tile.tileId) !in cohort } -> "tiles missing from the saved entities"
            else -> null
        }
    }
}
