package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationTimelineAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementRevealSequence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPaymentReasonSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementDetailSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementMeldSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementRankingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementRevealTimingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementSoundCueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementWinnerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.BuiltInWinSettlementTemplateKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.detailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.winningHandFaceDownIndices
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 將平台無關 request 轉成可持久化 Minecraft 胡牌結算舞台。
 *
 * @property templateRegistry 查詢規則專屬胡牌結算版型與格式器。
 * @property tileAssetRegistry 將公開展示牌面解析為平台素材，不查詢局內牌位置。
 * @property overlays 管理桌面 overlay 的暫時隱藏。
 * @property spawnGateway 生成並追蹤舞台 entity。
 * @property actionVocabularyRegistry 規則的動作用語，決定結算標題的和牌動作名稱。
 */
class WinSettlementPresentationScheduler(
    private val templateRegistry: WinSettlementPresentationTemplateRegistry,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val overlays: PersistentTableOverlayCoordinator,
    private val spawnGateway: EntitySpawnGateway,
    private val actionVocabularyRegistry: GameActionVocabularyRegistry,
) {
    /**
     * 排程並生成結算舞台。成功時依內容隱藏桌面 overlay 至舞台交接完成。
     *
     * @param world 生成舞台的世界。
     * @param tableId 對局所在牌桌識別碼。
     * @param matchId 演出所屬的場次。只隱藏這一場的桌上資訊。
     * @param presentationKey 舞台所屬的表演識別碼，見 [ActiveTablePresentations]。
     * @param controllerPos 牌桌 controller 方塊位置。
     * @param placement 舞台的位置與朝向。
     * @param earliestStartGameTime 舞台可開始的最早絕對 game time。
     * @param request 胡牌結算舞台顯示資料。
     * @param tileAssetsById 牌張識別碼到可顯示素材 key 的對應。
     * @param onSpawned 舞台生成之後、隱藏 overlay 之前立即呼叫，收到舞台結束時間。未能生成時不呼叫。
     * @return 舞台固定結束的絕對 game time。未能生成時為 null。
     */
    fun schedule(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        presentationKey: Uuid,
        controllerPos: BlockPos,
        placement: MahjongTileWallPlacement,
        earliestStartGameTime: Long,
        request: WinSettlementPresentationRequest,
        tileAssetsById: Map<Uuid, String>,
        onSpawned: (endGameTime: Long) -> Unit = {},
    ): Long? {
        val start = maxOf(world.gameTime, earliestStartGameTime)
        // 只列分數變化時不送任何 winner snapshot，實體因此是小面板。牌桌上贏家的牌已經攤開了，「誰放銃給誰」
        // 從分數增減就看得出來，面板再重現一次只是讓其他仍在局中的玩家乾等。
        val winners = request.winners.takeIf { request.includesWinnerDetails }.orEmpty().map { winner ->
            WinSettlementWinnerSnapshot(
                playerId = winner.playerId.toString(),
                seatIndex = winner.seatIndex,
                isAi = request.ranking.players.first { it.playerId == winner.playerId }.isAi,
                responsiblePlayerId = winner.responsiblePlayerId?.toString(),
                totalScore = winner.totalScore,
                handAssetKeys = winner.standingTileIds.mapNotNull(tileAssetsById::get),
                melds = winner.melds.map { meld ->
                    val tileIds = meld.tileIds.filter(tileAssetsById::containsKey)
                    val assets = tileIds.mapNotNull(tileAssetsById::get)
                    WinSettlementMeldSnapshot(assets, winningHandFaceDownIndices(tileIds, meld.faceDownTileIds))
                },
                winningTileAssetKey = winner.winningTileId?.let(tileAssetsById::get).orEmpty(),
                details = winner.detailFields.map { field ->
                    val formatter = templateRegistry.detailTextFormatter(field.id)
                    when (val value = field.value) {
                        is WinSettlementDetailValue.Quantities -> formatter.quantities(value.quantities).let { text ->
                            WinSettlementDetailSnapshot(field.id, WinSettlementPresentationEntity.DETAIL_TEXT, listOf(text.translationKey) + text.arguments)
                        }
                        is WinSettlementDetailValue.TileFaces -> WinSettlementDetailSnapshot(field.id, WinSettlementPresentationEntity.DETAIL_TILES, value.faces.map { it.toAssetKey(tileAssetRegistry) })
                        is WinSettlementDetailValue.Entries -> WinSettlementDetailSnapshot(
                            id = field.id,
                            type = WinSettlementPresentationEntity.DETAIL_ENTRIES,
                            values = formatter.entries(value.entries).entries.flatMap(::entrySnapshotValues),
                        )
                    }
                },
            )
        }
        // 本局結束時較早的胡牌只列贏家詳情，分數排行由最後一面合計。
        val rankings = if (request.includesScoreRanking) winSettlementRankingSnapshots(request) else emptyList()
        val template = templateRegistry.findTemplateForRule(request.ruleModuleId)
        val templateKey = template?.key ?: BuiltInWinSettlementTemplateKeys.GENERIC
        val reveal = template?.reveal ?: WinSettlementRevealSequence()
        val scoreRevealDelayTicks = WinSettlementPresentationEntity.scoreRevealDelayTicks(template?.root)
        val timing = WinSettlementRevealTimingSnapshot(
            initialFadeTicks = reveal.initialFadeTicks,
            entryStaggerTicks = reveal.entryStaggerTicks,
            scoreRevealTicks = reveal.scoreRevealTicks,
            readingTicks = reveal.readingTicks,
        )
        val soundCues = buildSoundCues(winners, reveal, timing, scoreRevealDelayTicks)
        val stage = WinSettlementPresentationEntity(type = ModEntities.winSettlementPresentation, world = world).apply {
            bindPresentation(presentationKey)
            configure(
                tableId = tableId,
                startGameTime = start,
                outcomeId = request.outcomeId,
                templateKey = templateKey,
                isTsumo = request.isTsumo,
                winActionLabelKey = winActionLabelKey(request.ruleModuleId, request.isTsumo),
                winners = winners,
                rankings = rankings,
                revealTiming = timing,
                customSoundCues = soundCues,
                firstWinnerPosition = request.firstWinnerPosition,
                winnerTotal = request.winnerTotal,
            )
            placeAt(placement.x, placement.y + WinSettlementPresentationEntity.STAGE_HEIGHT_ABOVE_TABLE, placement.z, placement.yaw, 0f)
        }
        if (!spawnGateway.spawn(world, stage, "win-settlement", tableId)) return null
        endEarlierCompactPanels(world, tableId, controllerPos, stage)
        onSpawned(stage.endGameTime)
        if (!request.includesWinnerDetails) {
            overlays.hideUntil(world, tableId, matchId, controllerPos, stage.endGameTime + BRIEF_PRESENTATION_HANDOFF_GRACE_TICKS)
        } else {
            overlays.hideUntilRemoved(world, tableId, matchId, controllerPos)
        }
        return stage.endGameTime
    }

    /**
     * 同一桌還在顯示的小面板最晚在 [stage] 開始時結束，兩面面板不重疊。
     *
     * @param world 舞台所在世界。
     * @param tableId 牌桌。
     * @param controllerPos 查詢範圍中心的控制方塊座標。
     * @param stage 剛生成的面板。
     */
    private fun endEarlierCompactPanels(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos, stage: WinSettlementPresentationEntity) {
        world.getEntitiesOfClass(
            WinSettlementPresentationEntity::class.java,
            AABB(controllerPos).inflate(STAGE_SEARCH_RADIUS),
        ) { it !== stage && it.managedTableId == tableId }.forEach { it.endCompactBy(stage.startGameTime) }
    }

    /**
     * 這次和牌動作在規則中的名稱。
     *
     * @param ruleModuleId 對局規則。
     * @param isTsumo 是否為自摸。
     * @return 名稱的 translation key。
     */
    private fun winActionLabelKey(ruleModuleId: String, isTsumo: Boolean): String {
        val actionId = if (isTsumo) BuiltInGameActionIds.TSUMO else BuiltInGameActionIds.RON
        return requireNotNull(actionVocabularyRegistry.find(ruleModuleId, actionId)) { "$actionId has a built-in label" }.labelKey
    }

    /**
     * 依贏家揭示時間軸建立聲音事件快照。
     *
     * @param winners 要顯示的贏家快照。
     * @param reveal 版型的聲音與揭示設定。
     * @param timing 舞台各階段的時間長度。
     * @param scoreRevealDelayTicks 分數揭示延遲的 tick 數。
     * @return 依時間軸排序的聲音快照。
     */
    private fun buildSoundCues(
        winners: List<WinSettlementWinnerSnapshot>,
        reveal: WinSettlementRevealSequence,
        timing: WinSettlementRevealTimingSnapshot,
        scoreRevealDelayTicks: Long,
    ): List<WinSettlementSoundCueSnapshot> {
        if (reveal.sounds.isEmpty() && reveal.entrySoundId == null && reveal.scoreSoundId == null) return emptyList()
        var winnerStart = 0L
        return buildList {
            winners.forEach { winner ->
                val entries = winner.details.filter { it.type == WinSettlementPresentationEntity.DETAIL_ENTRIES }
                    .sumOf { it.values.size / WinSettlementPresentationEntity.ENTRY_VALUE_COUNT }
                reveal.sounds.forEach { cue ->
                    val anchorTick = when (cue.anchor) {
                        PresentationTimelineAnchor.PANEL_START -> 0L
                        PresentationTimelineAnchor.ENTRIES_START -> timing.initialFadeTicks.toLong()
                        PresentationTimelineAnchor.AFTER_ENTRIES -> timing.initialFadeTicks + entries.toLong() * timing.entryStaggerTicks
                        PresentationTimelineAnchor.SCORE_REVEAL ->
                            timing.initialFadeTicks + entries.toLong() * timing.entryStaggerTicks + scoreRevealDelayTicks
                    }
                    add(WinSettlementSoundCueSnapshot(winnerStart + anchorTick + cue.offsetTicks, cue.soundId, cue.volume, cue.pitch))
                }
                reveal.entrySoundId?.let { soundId ->
                    repeat(entries) { entryIndex ->
                        add(
                            element = WinSettlementSoundCueSnapshot(
                                eventTick = winnerStart + timing.initialFadeTicks + entryIndex.toLong() * timing.entryStaggerTicks,
                                soundId = soundId,
                                volume = reveal.soundVolume,
                                pitch = reveal.soundPitch + entryIndex * 0.04f,
                            ),
                        )
                    }
                }
                reveal.scoreSoundId?.let { soundId ->
                    add(
                        element = WinSettlementSoundCueSnapshot(
                            eventTick = winnerStart + timing.initialFadeTicks + entries.toLong() * timing.entryStaggerTicks,
                            soundId = soundId,
                            volume = reveal.soundVolume,
                            pitch = reveal.soundPitch,
                        ),
                    )
                }
                winnerStart += WinSettlementPresentationEntity.winnerDurationTicks(winner, timing, scoreRevealDelayTicks)
            }
        }
    }

    private companion object {
        const val BRIEF_PRESENTATION_HANDOFF_GRACE_TICKS = 5L

        /** 找同桌小面板的範圍半徑，面板都擺在牌桌上方。 */
        const val STAGE_SEARCH_RADIUS = 8.0
    }
}

/**
 * 把一個顯示條目攤平成快照欄位，順序與數量見 [WinSettlementPresentationEntity.ENTRY_VALUE_COUNT]。
 *
 * @param entry 要轉換的顯示條目。
 * @return 依持久化欄位順序展開的字串。
 */
private fun entrySnapshotValues(entry: PresentationValue.EntryListValue.Entry): List<String> = listOf(
    entry.translationKey,
    entry.trailingText,
    entry.trailingTranslationKey.orEmpty(),
    entry.trailingTranslationArgument.orEmpty(),
    entry.emphasis.name,
    entry.translationArgument.orEmpty(),
)

/**
 * 結算面板的排名列。只列分數變化的精簡面板（例如中途胡牌）不列收付明細，完整明細在本局結束時隨胡牌詳情再列一次。
 *
 * @param request 胡牌結算呈現請求。
 * @return 依排行順序的排名列。
 */
internal fun winSettlementRankingSnapshots(request: WinSettlementPresentationRequest): List<WinSettlementRankingSnapshot> = request.ranking.players.map {
    WinSettlementRankingSnapshot(
        playerId = it.playerId.toString(),
        seatIndex = it.seatIndex,
        isAi = it.isAi,
        previousScore = it.previousScore,
        currentScore = it.currentScore,
        previousRank = it.previousRank,
        currentRank = it.currentRank,
        paymentReasons = request.paymentReasonsByPlayerId[it.playerId].orEmpty().takeIf { request.includesWinnerDetails }.orEmpty().map { reason ->
            SettlementPaymentReasonSnapshot(reason.reasonId, reason.amount)
        },
    )
}
