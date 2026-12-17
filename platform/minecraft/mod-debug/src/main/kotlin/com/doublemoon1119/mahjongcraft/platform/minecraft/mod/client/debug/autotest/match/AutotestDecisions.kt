package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandSource
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestHumanCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.DebugHumanCommandLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimerHold
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器給本機玩家的一個可選動作，以及它所屬的操作提示。
 *
 * @property prompt 動作所屬的操作提示。
 * @property action 動作。
 */
internal data class AutotestDecision(val prompt: PlayerDecisionPromptDto, val action: PlayerDecisionActionDto)

/** 本機玩家目前的操作提示，沒有等玩家操作時為 null。 */
internal val AutotestContext.currentPrompt: PlayerDecisionPromptDto?
    get() = GlobalContext.get().get<ClientDecisionPromptStore>().prompt

/**
 * 目前操作提示中可選的動作，供檢查失敗時說明。
 *
 * @return 動作識別碼，以逗號分隔。沒有操作提示時說明沒有。
 */
internal fun AutotestContext.offeredActions(): String = currentPrompt?.actions?.joinToString { it.actionId } ?: "No decision prompt"

/**
 * 等到伺服器給本機玩家指定的動作。
 *
 * @param actionId 動作識別碼，例如 `mahjongcraft:riichi/declare_riichi`。
 * @return 動作與它的操作提示。時限內沒有出現時為 null。
 */
internal suspend fun AutotestContext.waitForAction(actionId: String): AutotestDecision? {
    var decision: AutotestDecision? = null
    waitUntil {
        val prompt = currentPrompt
        decision = prompt?.actions?.firstOrNull { it.actionId == actionId }?.let { AutotestDecision(prompt, it) }
        decision != null
    }
    return decision
}

/**
 * 伺服器目前給本機玩家的操作提示識別碼：伺服器為玩家計時的決策，以及送給玩家時會用的提示。
 *
 * @return 操作提示識別碼。伺服器沒有等本機玩家操作時為 null。
 */
internal suspend fun AutotestContext.serverDecisionKey(): String? {
    val tableId = AutotestTable.tableId ?: return null
    val playerId = client.player?.uuid?.toKotlinUuid() ?: return null
    val services = AutotestWorldServices.services()
    val status = services.decisionTimerManager.getStatuses(tableId)[playerId] ?: return null
    val game = services.gameRepository.getGame(tableId) ?: return null
    return services.decisionPromptFactory.create(game, playerId, status.phase)?.decisionKey
}

/**
 * 等到本機玩家的操作提示與伺服器一致。
 *
 * - 伺服器為本機玩家計時時，等到本機收到同一個提示。
 * - 本機與伺服器都沒有提示時，只在伺服器確實沒有在等本機玩家，或場地的決策計時停住（見 [DebugDecisionTimerHold]）時算一致。
 *   伺服器在等本機玩家、只是還沒建立計時器（例如呈現剛播完）時繼續等，提示會隨之後建立的計時送來。
 *
 * @return 一致時為 true。
 */
internal suspend fun AutotestContext.waitUntilDecisionSynced(): Boolean = waitUntil {
    val key = currentPrompt?.decisionKey
    val serverKey = serverDecisionKey()
    when {
        key != serverKey -> false
        key != null -> true
        else -> serverIdleForLocalPlayer()
    }
}

/**
 * 伺服器是否確實沒有在等本機玩家操作，或場地的決策計時停住而不會送出提示。
 *
 * @return 不會再送提示來時為 true。
 */
private suspend fun AutotestContext.serverIdleForLocalPlayer(): Boolean {
    val tableId = AutotestTable.tableId ?: return true
    val playerId = client.player?.uuid?.toKotlinUuid() ?: return true
    if (AutotestWorldServices.debug().decisionTimerHold.holds(tableId)) return true
    val services = AutotestWorldServices.services()
    val game = services.gameRepository.getGame(tableId) ?: return true
    return services.decisionAuthorityResolver.currentDecision(game, playerId) == null
}

/**
 * 以操作介面相同的方式送出動作，等伺服器採用這位玩家送出的命令。
 *
 * - 動作需要選牌時，選第一張可選的牌。
 * - 只有一種選法的情境（例如立直時只有一張牌打出後仍聽牌）結果是確定的。
 * - 以伺服器採用的真人命令判斷（見 [DebugHumanCommandLog]）：送出後這位玩家多了一筆自己送出的命令才算接受。
 * - 本機提示換掉而伺服器沒有採用時以失敗結束：採用在交易內記錄，早於提示換掉，所以先讀提示再讀紀錄，讀到提示換掉時紀錄裡一定已有
 *   這次採用。
 *
 * @param decision 要送出的動作。
 * @return 伺服器採用時為 true；失敗時已記下原因。
 */
internal suspend fun AutotestContext.submit(decision: AutotestDecision): Boolean {
    val koin = GlobalContext.get()
    val gameId = koin.get<ClientDecisionPromptStore>().gameId ?: return false
    val playerId = client.player?.uuid?.toKotlinUuid() ?: return false
    val matchId = AutotestWorldServices.services().gameRepository.getGame(gameId)?.matchId ?: return false
    val commands = AutotestWorldServices.debug().humanCommands
    fun ownCommands() = commands.commands(matchId).count { it.playerId == playerId && it.source == HumanCommandSource.PLAYER }
    val before = ownCommands()
    val selection = decision.action.tileSelection
    val tileIds = selection?.eligibleTileIds?.take(selection.minCount.coerceAtLeast(1)).orEmpty()
    MahjongChannels.decisionSelection.sendToServer(
        json = koin.get<NetworkJson>(),
        value = PlayerDecisionSelectionDto(
            gameId = gameId.toString(),
            decisionKey = decision.prompt.decisionKey,
            kind = PlayerDecisionSelectionKindDto.ACTION,
            token = decision.action.token,
            tileIds = tileIds,
            submissionId = Uuid.random().toString(),
            panelMatchId = null,
        ),
    )
    val result = awaitOutcome("The server adopts ${decision.action.actionId}") {
        val moved = currentPrompt?.decisionKey != decision.prompt.decisionKey
        when {
            ownCommands() > before -> AutotestWaitOutcome.Ready(Unit)
            moved -> AutotestWaitOutcome.Failed("The prompt moved on without adopting ${decision.action.actionId}: ${AutotestHumanCommands.summary(commands.commands(matchId).filter { it.playerId == playerId })}")
            else -> AutotestWaitOutcome.Pending("Not adopted yet")
        }
    }
    return result is AutotestWaitResult.Ready || check("The server adopts ${decision.action.actionId}", passed = false, detail = (result as AutotestWaitResult.Failed).reason)
}
