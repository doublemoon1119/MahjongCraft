package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import kotlin.uuid.Uuid

/** 測試以視圖寫入客戶端桌況時使用的同步輪次。 */
internal const val TEST_EPOCH: Long = 1L

/** 測試對局視圖預設的場次。 */
internal val TEST_MATCH_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a1")

/** 登記內建規則的網路轉換集合。 */
internal fun bundledClientRegistries(): NetworkDtoRegistries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos)

/**
 * 送出一份視圖。還沒有同步輪次時先開始 [TEST_EPOCH]。
 *
 * @param tableId 桌子。
 * @param base 視圖內容。
 * @return 已套用時為 true。
 */
internal fun ClientMahjongStateStore.applyView(tableId: Uuid, base: ObserverBaseDto): Boolean {
    val epoch = currentEpoch ?: TEST_EPOCH.also { beginEpoch(it) }
    return apply(ObserverViewPayloadDto(venueId = tableId.toString(), epoch = epoch, base = base, automaticControl = ObserverAutomaticControlDto.None))
}

/**
 * 送出房間視圖。
 *
 * @param snapshot 房間快照。
 * @param registries 線路轉換集合，須能轉換 [snapshot] 的設定。
 * @return 已套用時為 true。
 */
internal fun ClientMahjongStateStore.applyRoomView(snapshot: RoomSnapshot, registries: NetworkDtoRegistries): Boolean = applyView(snapshot.id, ObserverBaseDto.Room(snapshot.toDto(registries)))

/**
 * 送出對局視圖。
 *
 * @param snapshot 對局快照。
 * @param revision 權威對局版本。
 * @param registries 線路轉換集合，須能轉換 [snapshot] 的設定。
 * @param aiPlayerIds 由 AI 操控的玩家。
 * @param handReadinessAnalysis 本人的手牌分析。
 * @param matchId 場次。
 * @param openingGeneration 開局世代。
 * @param config 這一場的設定。
 * @return 已套用時為 true。
 */
internal fun ClientMahjongStateStore.applyGameView(
    snapshot: TableStateSnapshot,
    revision: Long,
    registries: NetworkDtoRegistries,
    aiPlayerIds: List<Uuid> = emptyList(),
    handReadinessAnalysis: HandReadinessAnalysisDto? = null,
    matchId: Uuid = TEST_MATCH_ID,
    openingGeneration: Long = 0L,
    config: GameConfig = GameConfig(RiichiRuleConfig()),
): Boolean = applyView(
    tableId = snapshot.id,
    base = ObserverBaseDto.Game(
        matchId = matchId.toString(),
        openingGeneration = openingGeneration,
        revision = revision,
        config = config.toDto(registries),
        snapshot = snapshot.toDto(registries),
        aiPlayerIds = aiPlayerIds.map(Uuid::toString),
        ruleDecision = null,
        handReadinessAnalysis = handReadinessAnalysis,
        spectatorHandAnalysis = null,
    ),
)
