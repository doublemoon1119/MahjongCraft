package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestHistoryFixtureGeneration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilDecisionSynced
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.interactWith
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.showHand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenAutomationPage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.ShowcaseHistoryFixture
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.math.atan2
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 宣傳用的介面截圖：在同一個櫻花林場景裡，以玩家自己的視角拍房間、牌譜回放、對局與選擇動作。
 * 和牌結算面板從座位看會超出畫面，由 [ShowcaseScene] 以外部鏡頭拍。
 *
 * - 面板與提示使用玩家第一次安裝時的預設值，見 [ShowcasePresentations.show]。
 * - 看著牌桌打牌的截圖畫出第一人稱的手，其他截圖不畫。
 *
 * @property context 拍攝使用的環境。
 * @property robots 機器人的固定外觀。
 * @property guestId 坐在玩家左手邊的第二位玩家。
 * @property loadScenario 載入日麻 debug 場景並等演出播完，失敗時已記錄並回傳 false。
 * @property waitUntilReady 等鏡頭附近的地形畫好，畫面穩定。
 */
internal class ShowcaseInterface(
    private val context: AutotestContext,
    private val robots: ShowcaseRobots,
    private val guestId: Uuid,
    private val loadScenario: suspend (String) -> Boolean,
    private val waitUntilReady: suspend (Vec3, String) -> Unit,
) {
    /**
     * 拍坐滿的房間畫面，兩個 AI 使用不同的難度。房間畫面要已經打開。
     *
     * @param tableId 牌桌 ID。
     * @return 拍到時為 true。
     */
    suspend fun shootRoom(tableId: Uuid): Boolean {
        val koin = GlobalContext.get()
        val states = koin.get<ClientMahjongStateStore>()
        val strategies = states.roomSnapshot(tableId)?.aiPlayerIds.orEmpty().zip(ROOM_STRATEGIES)
        strategies.forEach { (aiId, key) ->
            MahjongChannels.roomAction.sendToServer(koin.get<NetworkJson>(), RoomActionDto.ChangeAiStrategy(tableId.toString(), aiId.toString(), key))
        }
        val changed = context.waitUntil { strategies.all { (aiId, key) -> states.roomSnapshot(tableId)?.aiPlayerStrategyKeys?.get(aiId) == key } }
        if (!context.check("The room shows the chosen AI difficulties", changed)) return false
        // 房間裡的玩家模型看向游標，把游標放在玩家臉的位置，模型就看向正前方。
        val window = context.client.window
        AutotestCursor.placeAt(context.client, (window.guiScaledWidth * ROOM_CURSOR_X).toInt(), (window.guiScaledHeight * ROOM_CURSOR_Y).toInt())
        return try {
            shootOwnView("ui-room", hidePlayer = false)
        } finally {
            AutotestCursor.release()
        }
    }

    /**
     * 依序拍牌譜回放、對局與選擇碰。
     *
     * @param tableId 牌桌 ID。
     * @param site 牌桌的位置。
     * @return 全部拍到時為 true。
     */
    suspend fun shootGame(tableId: Uuid, site: BlockPos): Boolean {
        // 回放畫面的背景是模糊的世界，先拍，背景裡才沒有桌上的面板。
        if (!shootReplay()) return false
        ShowcasePresentations.show()
        if (!loadScenario(ShowcaseScenarios.MIDGAME)) return false
        lookAtTable(site, HUD_PITCH)
        waitUntilReady(checkNotNull(context.client.player).eyePosition, "ui-game")
        if (!context.check("The discard prompt reaches the client", context.waitUntilDecisionSynced(), context.offeredActions())) return false
        context.client.setScreen(null)
        if (!shootOwnView("ui-game", showHand = true)) return false
        // 往下看，選擇動作的面板才不會蓋住手牌。
        lookAtTable(site, DECISION_PITCH)
        return shootPon(tableId)
    }

    /**
     * 打出剛摸到的牌，下家接著打出玩家可以碰的牌，拍選擇動作的畫面。
     *
     * @param tableId 牌桌 ID。
     * @return 拍到時為 true。
     */
    private suspend fun shootPon(tableId: Uuid): Boolean {
        val client = context.client
        val player = checkNotNull(client.player)
        val playerId = player.uuid.toKotlinUuid()
        val players = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players
        val drawn = players?.firstOrNull { it.id == playerId }?.hand?.lastDrawn
        val tile = drawn?.let { currentMatchTiles(client, tableId)[it.id] }
        if (!context.check("The drawn tile is on the client", tile != null) || tile == null) return false
        interactWith(client, player, tile)
        val pon = context.waitForAction(BuiltInGameActionIds.PON)
        if (!context.check("Pon is offered", pon != null, context.offeredActions())) return false
        client.setScreen(null)
        GlobalContext.get().get<PlayerDecisionHudController>().reopen()
        if (!context.check("The decision screen opens for the pon", context.waitForScreen("PlayerDecisionScreen"))) return false
        context.waitTicks(SCREEN_SETTLE_TICKS)
        return shootOwnView("ui-pon", showHand = true)
    }

    /**
     * 產生玩家與第二位玩家一起打的牌譜，回放到與滑鼠模式的宣傳圖相同的局面，以自由視角與玩家自己的座位各拍一張回放畫面。
     *
     * @return 兩張都拍到時為 true。
     */
    private suspend fun shootReplay(): Boolean {
        val server = checkNotNull(context.client.singleplayerServer)
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val fixture = ShowcaseHistoryFixture.of(dealer = playerId, guest = guestId)
        val generated = context.awaitDeferred("the replay fixture", AutotestHistoryFixtureGeneration.startSingle(server, fixture))
        val outcome = (generated as? AutotestWaitResult.Ready)?.value
        val matchId = outcome?.matchId
        if (!context.check("The replay fixture is generated", matchId != null, outcome?.failure ?: "$generated") || matchId == null) return false
        val history = GlobalContext.get().get<HistoryScreenController>()
        history.openFromCommand()
        if (!waitForPage(history, HistoryScreenAutomationPage.LIST)) return false
        if (!context.check("The history list switches to every match", history.automationShowAllMatches())) return false
        if (!waitForPage(history, HistoryScreenAutomationPage.LIST)) return false
        if (!context.check("The replay fixture is listed", history.automationOpenSummary(matchId))) return false
        if (!waitForPage(history, HistoryScreenAutomationPage.SUMMARY)) return false
        val participants = history.automationSnapshot()?.participantIds.orEmpty().map(Uuid::parse)
        val dealerSeat = participants.indexOf(playerId)
        if (!context.check("The player is in the replayed match", dealerSeat >= 0, "$participants")) return false
        if (!context.check("The replayed round opens", history.automationOpenRound(REPLAY_ROUND))) return false
        if (!waitForPage(history, HistoryScreenAutomationPage.ROUND_EVENTS)) return false
        // 伺服器在摘要之後另外送出這場的角色外觀，收到會蓋掉固定的牌面；事件是之後才要求的，載入時外觀一定已經送達。
        robots.dressHistory(matchId = Uuid.parse(matchId), playerIds = participants, people = setOf(playerId, guestId), ownIndex = dealerSeat)
        if (!context.check("The replay opens", history.automationOpenReplay(ShowcaseHistoryFixture.SHOT_STEP))) return false
        if (!waitForPage(history, HistoryScreenAutomationPage.ROUND_REPLAY)) return false
        context.waitUntil { history.automationSnapshot().let { it == null || it.failed || (it.replayTransactions != null && it.replaySettledStep == ShowcaseHistoryFixture.SHOT_STEP) } }
        val settled = history.automationSnapshot()?.replaySettledStep
        if (!context.check("The replay reaches the position of the mouse mode shot", settled == ShowcaseHistoryFixture.SHOT_STEP, "step $settled")) return false
        // 回放打開時是自由視角。
        context.waitTicks(SCREEN_SETTLE_TICKS)
        if (!shootOwnView("ui-replay-free")) return false
        if (!context.check("The replay is viewed from the player's own seat", history.automationViewReplaySeat(dealerSeat))) return false
        val atSeat = { history.automationReplaySeatView()?.let { it.settled && !it.turned && it.handProgress >= HAND_IN_PLACE } == true }
        context.waitUntil { history.automationSnapshot().let { it == null || it.failed } || atSeat() }
        if (!context.check("The replay camera and hand settle at the seat", atSeat(), "${history.automationReplaySeatView()}")) return false
        val captured = shootOwnView("ui-replay")
        history.automationClose()
        return captured
    }

    /**
     * 等牌譜瀏覽停在指定的頁面並載入完成。畫面關閉或讀取失敗時立即結束。
     *
     * @param history 牌譜畫面。
     * @param page 頁面。
     * @return 載入完成時為 true，否則已記為失敗的檢查。
     */
    private suspend fun waitForPage(history: HistoryScreenController, page: HistoryScreenAutomationPage): Boolean {
        context.waitUntil {
            val snapshot = history.automationSnapshot()
            if (snapshot == null) !history.automationOpenPending() else snapshot.failed || !snapshot.loading
        }
        val snapshot = history.automationSnapshot()
        val ready = snapshot != null && snapshot.page == page && !snapshot.loading && !snapshot.failed
        return context.check("The history ${page.name.lowercase()} page loads", ready, "page ${snapshot?.page}, failed ${snapshot?.failed}")
    }

    /**
     * 讓坐著的本機玩家面向牌桌中心。
     *
     * @param site 牌桌的位置。
     * @param pitch 視線的俯仰角度，正值朝下。
     */
    private fun lookAtTable(site: BlockPos, pitch: Float) {
        val player = checkNotNull(context.client.player)
        val center = Vec3.atBottomCenterOf(site)
        val yaw = Math.toDegrees(atan2(-(center.x - player.x), center.z - player.z)).toFloat()
        player.yRot = yaw
        player.yRotO = yaw
        player.yHeadRot = yaw
        player.yHeadRotO = yaw
        player.xRot = pitch
        player.xRotO = pitch
    }

    /**
     * 以本機玩家目前的視角截圖，包含介面。
     *
     * - 不畫第一人稱的手時，手以本機玩家隱形的方式隱藏，光影也會照做。
     * - 房間畫面會畫出本機玩家的模型，不能隱形，改由 [hidePlayer] 關掉，此時只要求原版不畫手。
     *
     * @param name 截圖名稱。
     * @param showHand 是否畫出第一人稱的手。
     * @param hidePlayer 不畫手時，截圖期間是否讓本機玩家隱形。
     * @return 拍到時為 true。
     */
    suspend fun shootOwnView(name: String, showHand: Boolean = false, hidePlayer: Boolean = true): Boolean {
        val player = checkNotNull(context.client.player)
        player.isInvisible = hidePlayer && !showHand
        context.client.showHand(showHand)
        return try {
            context.screenshot(name, context.client.screen)
        } finally {
            player.isInvisible = false
            context.client.showHand(true)
        }
    }

    private companion object {
        /** 房間畫面中兩個 AI 的難度，依加入順序。 */
        val ROOM_STRATEGIES = listOf(BuiltInAiStrategyKeys.BEGINNER, BuiltInAiStrategyKeys.ADVANCED)

        /** 房間畫面中玩家模型的臉的水平位置，畫面寬度的比例。 */
        const val ROOM_CURSOR_X = 0.23

        /** 房間畫面中玩家模型的臉的垂直位置，畫面高度的比例。 */
        const val ROOM_CURSOR_Y = 0.4

        /** 看對局的俯角，自己的手牌與對家的名牌都在畫面中，第一人稱的手不擋住剛摸到的牌。 */
        const val HUD_PITCH = 22.5f

        /** 選擇動作時的俯角，手牌在面板上方。 */
        const val DECISION_PITCH = 42f

        /** 畫面打開後等介面穩定的刻數。 */
        const val SCREEN_SETTLE_TICKS = 20

        /** 要回放的局。 */
        const val REPLAY_ROUND = 1

        /** 回放的手牌移到鏡頭前面的進度達到這個值就視為到位，動畫只會無限接近 1。 */
        const val HAND_IN_PLACE = 0.99
    }
}
