package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.WorldPace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitUntil
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.loadSavedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.savedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.Level
import java.util.UUID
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
 * 存下一次性桌上表演實體目前的資料。在伺服器執行緒呼叫。
 *
 * @param entity 伺服器上的實體。
 * @return 存檔資料。
 */
internal fun saveTablePresentation(entity: TablePresentationEntity): SavedTablePresentation = SavedTablePresentation(
    create = when (entity) {
        is WinSettlementPresentationEntity -> { level -> WinSettlementPresentationEntity(type = ModEntities.winSettlementPresentation, world = level) }
        is ExhaustiveDrawSettlementPresentationEntity -> { level -> ExhaustiveDrawSettlementPresentationEntity(type = ModEntities.exhaustiveDrawSettlementPresentation, world = level) }
        is MatchSettlementPresentationEntity -> { level -> MatchSettlementPresentationEntity(type = ModEntities.matchSettlementPresentation, world = level) }
        is WinCelebrationShowcaseEntity -> { level -> WinCelebrationShowcaseEntity(type = ModEntities.winCelebrationShowcase, world = level) }
        is WinCelebrationEffectEntity -> { level -> WinCelebrationEffectEntity(type = ModEntities.winCelebrationEffect, world = level) }
        is MahjongSoundTimelineEntity -> { level -> MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level) }
        else -> error("Not a known table presentation: ${entity.type}")
    },
    data = entity.savedData(),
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
            loadSavedData(presentation.data)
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
 * 等到實體在伺服器移除，再等一次同步界線，然後等客戶端也移除。回傳 true 時，伺服器在移除之前送出的封包客戶端都已處理。
 *
 * - 世界照常運行時，同步界線見 [awaitSyncBoundary]。
 * - 世界停在觀察暫停中時一刻一刻推進著等（見 [WorldPace.Held]）；每次停住都等用戶端套用，本身就是同步界線。
 *
 * @param ids 實體識別碼。
 * @param pace 世界前進的方式。
 * @return 是否已移除。
 */
internal suspend fun AutotestContext.waitUntilTablePresentationsRemoved(ids: List<UUID>, pace: WorldPace = WorldPace.Running): Boolean {
    val serverRemoved = waitUntil(pace) { onServer { server -> ids.none { id -> server.overworld().getEntity(id) != null } } }
    return serverRemoved &&
        (pace is WorldPace.Held || awaitSyncBoundary()) &&
        waitUntil(pace) {
            ids.none { id -> client.level?.entitiesForRendering()?.any { it.uuid == id } == true }
        }
}

/**
 * 以存檔資料重新載入，加入世界後在同一個伺服器工作內立刻執行第一次 tick，檢查伺服器在第一次 tick 就移除它們，
 * 而且客戶端從未把它們當成已確認的。
 *
 * - 「從未確認」以重新載入之前就開始的 [AutotestDisplayConfirmations] 判斷，等到移除之後才結束紀錄。
 * - 對照：同一份紀錄期間，以一張合成展示桌仍有效的識別碼擺一個很久以後才播放的聲音時間線，紀錄要記到它被確認；之後結束那張
 *   展示桌，它就移除。
 *
 * - [validControl] 不為 null 時，在同一個伺服器工作內也載入這份仍然有效的資料並執行第一次 tick，它必須留著：證明那一刻原本的
 *   表演仍有效，[saved] 被移除只能是因為它與 [validControl] 不同的地方。留下的對照之後照常播完。
 * - 原本的表演有期限時（例如 [validControl] 要在它到期前載入），在觀察暫停中呼叫並傳入 [WorldPace.Held]：所有等待都一刻
 *   一刻推進，用掉的刻數每次都一樣。
 *
 * @param saved 存檔資料。
 * @param which 說明是哪一種，用於檢查名稱。
 * @param validControl 同一刻應該留下的對照資料；沒有對照時為 null。
 * @param pace 世界前進的方式。
 */
internal suspend fun AutotestContext.checkReloadedTablePresentationsNeverShown(
    saved: List<SavedTablePresentation>,
    which: String,
    validControl: List<SavedTablePresentation>? = null,
    pace: WorldPace = WorldPace.Running,
) {
    AutotestDisplayConfirmations.observe { confirmations ->
        checkConfirmationControl(confirmations, which, pace)
        val reloaded = onServer { server ->
            val entities = reloadTablePresentationEntities(server, saved)
            val controls = validControl?.let { reloadTablePresentationEntities(server, it) }.orEmpty()
            (entities + controls).forEach(TablePresentationEntity::tick)
            Triple(entities.map(TablePresentationEntity::getUUID), entities.all(TablePresentationEntity::isRemoved), controls.none(TablePresentationEntity::isRemoved))
        }
        val (ids, removedOnFirstTick, controlsKept) = reloaded
        if (validControl != null) check("Valid reloaded copies stay on the same tick as the table presentations $which", controlsKept)
        check("Reloaded table presentations $which are removed on their first tick", removedOnFirstTick)
        check("Reloaded table presentations $which are removed", waitUntilTablePresentationsRemoved(ids, pace))
        check("The client never shows reloaded table presentations $which", !confirmations.anyConfirmed(ids))
    }
}

/**
 * 確認紀錄的對照：擺一個應該顯示的聲音時間線，紀錄記到它被確認後結束它的展示桌並等它移除。
 *
 * @param confirmations 客戶端確認紀錄。
 * @param which 說明是哪一種，用於檢查名稱。
 * @param pace 世界前進的方式。
 */
private suspend fun AutotestContext.checkConfirmationControl(confirmations: AutotestDisplayConfirmations, which: String, pace: WorldPace) {
    val active = AutotestWorldServices.services().activeTablePresentations
    val previewTable = Uuid.random()
    val control = onServer { server ->
        val level = server.overworld()
        val position = server.playerList.players.first().position()
        val entity = MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
            placeAt(position.x, position.y + 1.0, position.z, 0f, 0f)
            configure(tableId = previewTable, soundId = CONTROL_SOUND_ID, volume = 0f, pitch = 1f, playAtGameTime = level.gameTime + CONTROL_PLAY_TICKS)
            bindPresentation(active.previewKey(previewTable))
        }
        check(level.addFreshEntity(entity)) { "The control sound timeline was not added" }
        entity.uuid
    }
    try {
        val recorded = waitUntil(pace) { confirmations.allConfirmed(listOf(control)) }
        check("The client confirmation record has a shown control before reloading table presentations $which", recorded)
    } finally {
        withContext(NonCancellable) { onServer { _ -> active.endPreview(previewTable) } }
    }
    check("The control sound timeline is removed once its preview ends", waitUntilTablePresentationsRemoved(listOf(control), pace))
}

/** 對照聲音時間線播放前的刻數，遠在它被移除之後。 */
private const val CONTROL_PLAY_TICKS = 20L * 60L

/** 對照聲音時間線的聲音；它在播放前就移除，音量也是 0。 */
private const val CONTROL_SOUND_ID = "mahjongcraft:voice.taiwan.chi"
