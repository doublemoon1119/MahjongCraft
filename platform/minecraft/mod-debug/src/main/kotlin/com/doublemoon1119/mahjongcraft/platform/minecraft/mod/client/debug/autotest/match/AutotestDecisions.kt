package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameCommandResult
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandSource
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestHumanCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.armHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.awaitHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestObservationPauses
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.DebugHumanCommandLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimerHold
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器給本機玩家的一個可選動作，以及它所屬的操作提示。
 *
 * @property prompt 動作所屬的操作提示。
 * @property action 動作。
 * @property decisionRevision 讀到提示時伺服器上對局的決策版本。
 * @property timeoutHold 從讀到提示起擋住場地逾時認領的持有，[submit] 結束時關掉；見 [waitForAction]。
 */
internal class AutotestDecision(
    val prompt: PlayerDecisionPromptDto,
    val action: PlayerDecisionActionDto,
    val decisionRevision: Long,
    val timeoutHold: AutoCloseable,
)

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
 * 等到伺服器給本機玩家指定的動作，並擋住場地的逾時直到 [submit] 結束，所以讀到提示到伺服器採用之間不會被逾時代打搶先。
 *
 * - 先登記在伺服器為本機玩家計時、提示中有這個動作的那一刻結束時暫停世界（見 [armHold]），計時最多走了一刻。暫停時伺服器的提示不會
 *   再變，等用戶端收到同一個提示；伺服器的提示換掉時以失敗結束。
 * - 仍暫停時讀用戶端的提示、擋住逾時（見 [DebugDecisionTimeoutHold]：計時與提示照常，到期的決策先不代打），再放行世界：世界暫停時
 *   伺服器拒絕玩家的選擇，所以送出要在放行之後。
 * - 沒有送出時，擋住在步驟結束時關掉並記為失敗，見 [AutotestContext.checkDecisionTimeoutsReleased]。
 *
 * @param actionId 動作識別碼，例如 `mahjongcraft:riichi/declare_riichi`。
 * @param table 玩家所在的牌桌。預設為自動測試的標準牌桌。
 * @return 動作與它的操作提示。沒有牌桌、伺服器與用戶端的提示不同或無法暫停時為 null，失敗已記為檢查。
 */
internal suspend fun AutotestContext.waitForAction(actionId: String, table: Uuid? = AutotestTable.tableId): AutotestDecision? {
    val tableId = table ?: return null.also { check("A table is set up before waiting for $actionId", passed = false) }
    val playerId = client.player?.uuid?.toKotlinUuid() ?: return null.also { check("The local player exists before waiting for $actionId", passed = false) }
    val idle = onServer { server -> !AutotestObservationPauses.holding(server) && !AutotestObservationPauses.pending(server) }
    if (!check("No other observation pause is in use while waiting for $actionId", idle)) return null
    try {
        val armed = armHold { server -> serverOffers(server, tableId, playerId, actionId) }
        if (!awaitHold("the prompt with $actionId", armed)) return null
        val server = onServer { current -> serverPrompt(current, tableId, playerId)?.decisionKey to AutotestWorldServices.services(current).authoritativeStore.state.value.games[tableId]?.decisionRevision }
        // 提示在暫停的那一刻已送出，用戶端可能還沒處理；世界暫停時伺服器的提示不會再變，等用戶端收到同一個提示。
        val received = awaitOutcome("the client receives the server's prompt with $actionId") {
            val key = currentPrompt?.decisionKey
            val now = onServer { current -> serverPrompt(current, tableId, playerId)?.decisionKey }
            when {
                now != server.first -> AutotestWaitOutcome.Failed("The server prompt changed while the world was held: ${server.first} -> $now")
                key == server.first -> AutotestWaitOutcome.Ready(Unit)
                else -> AutotestWaitOutcome.Pending("client $key, server ${server.first}")
            }
        }
        val prompt = currentPrompt
        val action = prompt?.actions?.firstOrNull { it.actionId == actionId }
        val matched = received is AutotestWaitResult.Ready && prompt != null && action != null && server.second != null
        val detail = (received as? AutotestWaitResult.Failed)?.reason ?: "client ${prompt?.decisionKey}, server ${server.first}"
        if (!check("The client holds the server's prompt with $actionId", matched, detail)) return null
        val hold = AutotestWorldServices.debug().decisionTimeoutHold.open(tableId)
        decisionTimeoutHolds += hold
        return AutotestDecision(checkNotNull(prompt), checkNotNull(action), checkNotNull(server.second), hold)
    } finally {
        withContext(NonCancellable) { releaseWorld() }
    }
}

/**
 * 伺服器正在為 [playerId] 計時的決策提示。在伺服器執行緒呼叫。
 *
 * @param server 伺服器。
 * @param tableId 牌桌。
 * @param playerId 玩家。
 * @return 提示；伺服器沒有為這位玩家計時時為 null。
 */
private fun serverPrompt(server: MinecraftServer, tableId: Uuid, playerId: Uuid): PlayerDecisionPromptDto? {
    val services = AutotestWorldServices.services(server)
    val status = services.decisionTimerManager.getStatuses(tableId)[playerId] ?: return null
    val game = services.authoritativeStore.state.value.games[tableId] ?: return null
    return services.decisionPromptFactory.create(game, playerId, status.phase)
}

/**
 * 伺服器是否正在為 [playerId] 計時，提示中有 [actionId]。在伺服器執行緒呼叫。
 *
 * @param server 伺服器。
 * @param tableId 牌桌。
 * @param playerId 玩家。
 * @param actionId 動作識別碼。
 * @return 有時為 true。
 */
private fun serverOffers(server: MinecraftServer, tableId: Uuid, playerId: Uuid, actionId: String): Boolean = serverPrompt(server, tableId, playerId)?.actions?.any { it.actionId == actionId } == true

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
 * - 伺服器的決策版本變了而沒有採用時以失敗結束：採用與版本改變在同一個交易內，所以先讀版本再讀紀錄，讀到版本變了時紀錄裡一定已有
 *   這次採用。以伺服器的版本判斷，不受用戶端提示送達時機影響。
 * - 伺服器跑過 [MAX_ADOPTION_TICKS] 刻仍沒有採用、版本也沒有變時以失敗結束：伺服器拒絕了這次送出，而逾時擋住時對局不會自己前進。
 * - 結束時（含失敗）關掉 [AutotestDecision.timeoutHold]。
 *
 * @param decision 要送出的動作。
 * @return 伺服器採用時為 true；失敗時已記下原因。
 */
internal suspend fun AutotestContext.submit(decision: AutotestDecision): Boolean {
    try {
        return submitHeld(decision)
    } finally {
        decision.timeoutHold.close()
        decisionTimeoutHolds -= decision.timeoutHold
    }
}

/**
 * [submit] 的本體，逾時仍擋住。
 *
 * @param decision 要送出的動作。
 * @return 伺服器採用時為 true；失敗時已記下原因。
 */
private suspend fun AutotestContext.submitHeld(decision: AutotestDecision): Boolean {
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
    val server = client.singleplayerServer ?: return false
    val sentAt = server.tickCount
    val result = awaitOutcome("The server adopts ${decision.action.actionId}") {
        val elapsed = server.tickCount - sentAt
        val moved = AutotestWorldServices.services().gameRepository.getGame(gameId)?.decisionRevision != decision.decisionRevision
        when {
            ownCommands() > before -> AutotestWaitOutcome.Ready(Unit)
            moved -> AutotestWaitOutcome.Failed("The prompt moved on without adopting ${decision.action.actionId}: ${AutotestHumanCommands.summary(commands.commands(matchId).filter { it.playerId == playerId })}")
            elapsed > MAX_ADOPTION_TICKS -> AutotestWaitOutcome.Failed("Not adopted after $elapsed server ticks")
            else -> AutotestWaitOutcome.Pending("Not adopted yet")
        }
    }
    return result is AutotestWaitResult.Ready || check("The server adopts ${decision.action.actionId}", passed = false, detail = (result as AutotestWaitResult.Failed).reason)
}

/** [submit] 等伺服器採用時，最多等的伺服器刻數。 */
private const val MAX_ADOPTION_TICKS = 6000

/**
 * 以本機玩家的身分在伺服器送出命令。等到准許遊戲推進才送出，被擋下時等到再次准許後重送。
 *
 * @param tableId 牌桌。
 * @param playerId 本機玩家。
 * @param command 命令。
 * @return 伺服器的處理結果。
 */
internal suspend fun dispatchAsLocalPlayer(tableId: Uuid, playerId: Uuid, command: GameCommand): GameCommandResult {
    val services = AutotestWorldServices.services()
    val debug = AutotestWorldServices.debug()
    return debug.gameplayAdmission.runAdmitted {
        withContext(services.dispatchers.main) { debug.gameFlowCoordinator.dispatch(tableId, playerId, command) }
    }
}
