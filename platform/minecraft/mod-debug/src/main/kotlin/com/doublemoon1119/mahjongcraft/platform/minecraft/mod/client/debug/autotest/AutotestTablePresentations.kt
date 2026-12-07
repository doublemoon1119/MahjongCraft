package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.WinSettlementPresentationEntity
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.Level
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 一個一次性桌上表演實體的存檔資料，以及建立同一種實體的方法。
 *
 * @property create 在指定世界建立同一種、還沒載入資料的實體。
 * @property data 存檔資料。
 */
internal class SavedTablePresentation(val create: (Level) -> TablePresentationEntity, val data: CompoundTag) {
    /**
     * 同一份存檔資料，只把表演識別碼換成 [key]。
     *
     * @param key 換上的表演識別碼。
     * @return 換過識別碼的存檔資料。
     */
    fun withKey(key: Uuid): SavedTablePresentation = SavedTablePresentation(create = create, data = data.copy().apply { putString(PRESENTATION_KEY_NBT, key.toString()) })

    private companion object {
        /** 表演識別碼的存檔鍵，與實體存檔相同。 */
        const val PRESENTATION_KEY_NBT = "TablePresentationKey"
    }
}

/**
 * 等待實體移除的結果。
 *
 * @property removed 是否已在伺服器與客戶端移除。
 * @property everConfirmed 客戶端是否曾把其中任一個當成已確認的。
 */
internal data class TablePresentationRemoval(val removed: Boolean, val everConfirmed: Boolean)

/**
 * 存下一次性桌上表演實體目前的資料。在伺服器執行緒呼叫。
 *
 * @param entity 伺服器上的實體。
 * @return 存檔資料。
 */
internal fun saveTablePresentation(entity: TablePresentationEntity): SavedTablePresentation = SavedTablePresentation(
    create = when (entity) {
        is WinSettlementPresentationEntity -> { level -> WinSettlementPresentationEntity(world = level) }
        is ExhaustiveDrawSettlementPresentationEntity -> { level -> ExhaustiveDrawSettlementPresentationEntity(world = level) }
        is MatchSettlementPresentationEntity -> { level -> MatchSettlementPresentationEntity(world = level) }
        is WinCelebrationShowcaseEntity -> { level -> WinCelebrationShowcaseEntity(world = level) }
        is WinCelebrationEffectEntity -> { level -> WinCelebrationEffectEntity(world = level) }
        is MahjongSoundTimelineEntity -> { level -> MahjongSoundTimelineEntity(world = level) }
        else -> error("Not a known table presentation: ${entity.type}")
    },
    data = CompoundTag().also(entity::saveWithoutId),
)

/**
 * 以存檔資料在主世界載入實體並換新的識別碼加入世界，像從存檔載入一樣是未確認的。在伺服器執行緒呼叫。
 *
 * @param server 伺服器。
 * @param saved 存檔資料。
 * @return 加入世界的實體識別碼。
 */
internal fun reloadTablePresentations(server: MinecraftServer, saved: List<SavedTablePresentation>): List<UUID> = reloadTablePresentationEntities(server, saved).map(TablePresentationEntity::getUUID)

/**
 * 與 [reloadTablePresentations] 相同，回傳加入世界的實體。在伺服器執行緒呼叫。
 *
 * @param server 伺服器。
 * @param saved 存檔資料。
 * @return 加入世界的實體。
 */
private fun reloadTablePresentationEntities(server: MinecraftServer, saved: List<SavedTablePresentation>): List<TablePresentationEntity> {
    val level = server.overworld()
    return saved.map { presentation ->
        val entity = presentation.create(level).apply {
            load(presentation.data)
            setUUID(UUID.randomUUID())
        }
        check(level.addFreshEntity(entity)) { "The reloaded ${entity.type} was not added" }
        entity
    }
}

/**
 * 客戶端上的一次性桌上表演實體。
 *
 * @param id 實體識別碼。
 * @return 實體。客戶端沒有這個實體或不是一次性桌上表演時為 null。
 */
internal fun AutotestContext.clientTablePresentation(id: UUID): TablePresentationEntity? = client.level?.entitiesForRendering()?.firstOrNull { it.uuid == id } as? TablePresentationEntity

/**
 * 等到實體在伺服器與客戶端都已移除，期間每次檢查都記下客戶端是否曾把其中任一個當成已確認的。
 *
 * @param ids 實體識別碼。
 * @return 是否已移除，以及客戶端是否曾確認。
 */
internal suspend fun AutotestContext.waitUntilTablePresentationsRemoved(ids: List<UUID>): TablePresentationRemoval {
    var everConfirmed = false
    val removed = waitUntil(TABLE_PRESENTATION_SYNC_TIMEOUT) {
        everConfirmed = everConfirmed || ids.any { id -> clientTablePresentation(id)?.displayConfirmed == true }
        onServer { server -> ids.none { id -> server.overworld().getEntity(id) != null } } &&
            ids.none { id -> client.level?.entitiesForRendering()?.any { it.uuid == id } == true }
    }
    return TablePresentationRemoval(removed = removed, everConfirmed = everConfirmed)
}

/**
 * 以存檔資料重新載入，加入世界後在同一個伺服器工作內立刻執行第一次 tick，檢查伺服器在第一次 tick 就移除它們，
 * 而且客戶端從未把它們當成已確認的。
 *
 * @param saved 存檔資料。
 * @param which 說明是哪一種，用於檢查名稱。
 */
internal suspend fun AutotestContext.checkReloadedTablePresentationsNeverShown(saved: List<SavedTablePresentation>, which: String) {
    val (ids, removedOnFirstTick) = onServer { server ->
        val entities = reloadTablePresentationEntities(server, saved)
        entities.forEach(TablePresentationEntity::tick)
        entities.map(TablePresentationEntity::getUUID) to entities.all(TablePresentationEntity::isRemoved)
    }
    check("Reloaded table presentations $which are removed on their first tick", removedOnFirstTick)
    val result = waitUntilTablePresentationsRemoved(ids)
    check("Reloaded table presentations $which are removed", result.removed)
    check("The client never shows reloaded table presentations $which", !result.everConfirmed)
}

/** 等伺服器處理與客戶端收到一次性桌上表演變化的最長時間。 */
private val TABLE_PRESENTATION_SYNC_TIMEOUT = 10.seconds
