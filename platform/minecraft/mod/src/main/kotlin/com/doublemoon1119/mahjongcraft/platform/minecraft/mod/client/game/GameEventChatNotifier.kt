package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.buildMatchResultChatText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.buildRoundResultChatText
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.aiPlayerDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundOutcomeDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 把伺服器送來的結算結果（和牌或流局）組成一則聊天訊息，依結算後名次列出每位玩家結算前後的名次與分數。
 *
 * 自己分數沒變的玩家也可能因為別人分數改變而名次升降，因此固定列出所有玩家。前後分數與名次原樣使用 [result] 的值，
 * 不比對 client 保存的快照。本局在這次和牌後仍繼續時，標題為和牌而不是本局結束。
 *
 * @param result 伺服器送來的結算結果。
 * @param actionVocabularyRegistry 依規則查詢自摸、流局宣告等動作用語。
 * @param roundOutcomeDisplayNameRegistry 規則特殊結果（例如日麻的流局滿貫）的顯示名稱。
 * @param exhaustiveDrawReasonDisplayNameRegistry 流局原因的顯示名稱。
 * @param playerDisplayName 選用的玩家名稱解析。
 * @return 結算結果的聊天訊息。
 */
fun buildRoundResultChatMessage(
    result: RoundResultPayloadDto,
    actionVocabularyRegistry: GameActionVocabularyRegistry,
    roundOutcomeDisplayNameRegistry: RoundOutcomeDisplayNameRegistry,
    exhaustiveDrawReasonDisplayNameRegistry: ExhaustiveDrawReasonDisplayNameRegistry,
    playerDisplayName: ((Uuid, Boolean) -> String)? = null,
): Component {
    val orderedAiPlayerIds = result.players.filter { it.isAi }.sortedBy { it.seatIndex }.map { parseCanonicalUuid(it.playerId) }
    val details: MutableComponent = Component.empty()
    result.players.sortedBy { it.currentRank }.forEachIndexed { index, player ->
        val playerId = parseCanonicalUuid(player.playerId)
        if (index > 0) details.append(Component.literal("\n"))
        details.append(
            Component.translatable(
                MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE,
                playerDisplayName?.invoke(playerId, player.isAi)
                    ?: resolvePlayerDisplayName(playerId, player.isAi, orderedAiPlayerIds),
                player.previousRank.toString(),
                player.currentRank.toString(),
                rankChangeSymbol(player.previousRank, player.currentRank),
                player.previousScore.toString(),
                player.currentScore.toString(),
            ),
        )
    }
    val outcomeText = roundOutcomeText(
        result = result,
        actionVocabularyRegistry = actionVocabularyRegistry,
        roundOutcomeDisplayNameRegistry = roundOutcomeDisplayNameRegistry,
        exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNameRegistry,
    )
    return buildRoundResultChatText(outcomeText, details, result.roundContinues)
}

/**
 * 結算結果的顯示文字：自摸與榮和使用規則的動作名稱。其他結果依序查規則的動作用語（例如九種九牌）、
 * 特殊結果名稱與流局原因名稱，都沒有登記時流局退回通用流局文字、和牌顯示結果 ID。
 *
 * @param result 欲顯示的權威結算結果。
 * @param actionVocabularyRegistry 規則專屬動作用語。
 * @param roundOutcomeDisplayNameRegistry 特殊結算結果的顯示名稱。
 * @param exhaustiveDrawReasonDisplayNameRegistry 流局原因的顯示名稱。
 * @return 本地化結果名稱。未知和牌結果使用原始識別碼。
 */
private fun roundOutcomeText(
    result: RoundResultPayloadDto,
    actionVocabularyRegistry: GameActionVocabularyRegistry,
    roundOutcomeDisplayNameRegistry: RoundOutcomeDisplayNameRegistry,
    exhaustiveDrawReasonDisplayNameRegistry: ExhaustiveDrawReasonDisplayNameRegistry,
): Component = when (result.outcomeId) {
    BuiltInRoundOutcomeIds.TSUMO -> Component.translatable(winActionLabelKey(actionVocabularyRegistry, result.ruleModuleId, BuiltInGameActionIds.TSUMO))
    BuiltInRoundOutcomeIds.RON -> Component.translatable(winActionLabelKey(actionVocabularyRegistry, result.ruleModuleId, BuiltInGameActionIds.RON))
    else -> (
        actionVocabularyRegistry.find(result.ruleModuleId, result.outcomeId)?.messageKey
            ?: roundOutcomeDisplayNameRegistry.find(result.outcomeId)
            ?: exhaustiveDrawReasonDisplayNameRegistry.find(result.outcomeId)
        )?.let(Component::translatable)
        ?: when (result.kind) {
            RoundResultKindDto.DRAW -> Component.translatable(MinecraftMessageKeys.GAME_ACTION_EXHAUSTIVE_DRAW)
            RoundResultKindDto.WIN -> Component.literal(result.outcomeId)
        }
}

/**
 * 將名次變化轉為方向符號。
 *
 * @param previousRank 結算前名次。
 * @param newRank 結算後名次。
 * @return 名次數字變小時為 ↑、變大時為 ↓，不變時為 →。
 */
private fun rankChangeSymbol(previousRank: Int, newRank: Int): String = when {
    newRank < previousRank -> "↑"
    newRank > previousRank -> "↓"
    else -> "→"
}

/**
 * 把對局結束事件（[GameAction.MatchEnded]）組成一則列出最終名次的聊天訊息。
 *
 * 排名（含同分決勝判準）交給 [module]（[MahjongRuleModule.compareForMatchRanking]），不在這裡寫死。
 *
 * @param action 欲呈現的對局事件。
 * @param newSnapshot 結束對局的可見桌況。
 * @param aiPlayerIds 由 AI 操控的玩家。
 * @param module 提供權威排名排序的規則模組。
 * @param historyCommand 選用的本地歷史畫面開啟命令，不以保存完成為前提。
 * @param playerDisplayName 選用的玩家名稱解析。
 * @return 不是對局結束事件時回傳 null，代表呼叫端不需要顯示任何訊息。
 */
fun buildMatchResultChatMessage(
    action: GameAction,
    newSnapshot: TableStateSnapshot,
    aiPlayerIds: Set<Uuid>,
    module: MahjongRuleModule<*>,
    historyCommand: String? = null,
    playerDisplayName: ((Uuid, Boolean) -> String)? = null,
): Component? {
    if (action !is GameAction.MatchEnded) return null

    val details = Component.empty()
    appendRankingLines(details, newSnapshot.players.sortedWith(module.compareForMatchRanking()), aiPlayerIds, playerDisplayName)
    if (historyCommand != null) details.append(Component.literal("\n").append(Component.translatable(HISTORY_OPEN_HINT_KEY).withStyle(ChatFormatting.AQUA)))
    return buildMatchResultChatText(details, historyCommand?.let { ClickEvent(ClickEvent.Action.RUN_COMMAND, it) })
}

/** 對局歷史畫面入口說明的翻譯鍵。 */
private const val HISTORY_OPEN_HINT_KEY = MinecraftHistoryScreenKeys.OPEN_HINT

/**
 * 將已排序的玩家依序編號並附加至排名訊息。
 *
 * @param message 接收排名文字的訊息，會直接更新。
 * @param rankedPlayers 依最終排名排列的玩家。
 * @param aiPlayerIds 由 AI 操控的玩家識別碼。
 * @param playerDisplayName 自訂名稱解析器。未提供時使用玩家清單與 AI 名稱。
 */
private fun appendRankingLines(
    message: MutableComponent,
    rankedPlayers: List<MahjongPlayerSnapshot>,
    aiPlayerIds: Set<Uuid>,
    playerDisplayName: ((Uuid, Boolean) -> String)?,
) {
    val orderedAiPlayerIds = rankedPlayers.filter { it.id in aiPlayerIds }.sortedBy { it.initialSeatIndex }.map { it.id }
    rankedPlayers.forEachIndexed { index, player ->
        if (index > 0) message.append(Component.literal("\n"))
        message.append(
            Component.translatable(
                MinecraftMessageKeys.RANKING_LINE,
                (index + 1).toString(),
                playerDisplayName?.invoke(player.id, player.id in aiPlayerIds)
                    ?: resolvePlayerDisplayName(player.id, player.id in aiPlayerIds, orderedAiPlayerIds),
                player.score.toString(),
            ),
        )
    }
}

/**
 * 真人玩家的麻將 Uuid 就是其 Minecraft 帳號 Uuid（見 `MahjongTableRoomService.join`），可以直接查
 * 玩家清單解析出帳號名稱。AI 使用座位順序命名，查不到真人名稱時使用短 ID。
 *
 * @param id 玩家識別碼。
 * @param isAi 是否由 AI 操控。
 * @param orderedAiPlayerIds 依初始座位排列的 AI 玩家識別碼。
 * @return AI 名稱、玩家清單中的名稱，或識別碼的前八個字元。
 */
private fun resolvePlayerDisplayName(id: Uuid, isAi: Boolean, orderedAiPlayerIds: List<Uuid>): String {
    if (isAi) return aiPlayerDisplayName(id, orderedAiPlayerIds)
    val name = Minecraft.getInstance().connection?.getPlayerInfo(id.toJavaUuid())?.profile?.name
    return name ?: id.toString().take(8)
}

/**
 * 和牌動作在規則中的名稱。核心的自摸與榮和一定有內建用語。
 *
 * @param actionVocabularyRegistry 規則專屬動作用語。
 * @param ruleModuleId 對局規則。
 * @param actionId 自摸或榮和的動作識別碼。
 * @return 名稱的 translation key。
 */
private fun winActionLabelKey(actionVocabularyRegistry: GameActionVocabularyRegistry, ruleModuleId: String?, actionId: String): String = requireNotNull(actionVocabularyRegistry.find(ruleModuleId, actionId)) { "$actionId has a built-in label" }.labelKey
