package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.arguments
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.hasKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 房主與管理員以指令操作牌桌，玩家以指令開啟畫面與切換本機開關。
 *
 * - 房間排除兩位沒有上線過的玩家後，`room allow` 先解除指定的一位，再以 `all` 解除剩下的，結果都印在聊天中。
 * - 對局進行中，`table list` 列出這張牌桌的座標，補全也列得出來；`table abort` 中止這一場，玩家回到房間，聊天註明由管理員中止。
 * - 主題與 HUD 位置編輯器的指令直接開啟對應的畫面；標籤開關的 `on` 與 `off` 設成指定狀態，重複設定時說明沒有改變。
 */
internal object AutotestCommandsStep : AutotestStep {
    override val id: String = "commands"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        val freed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the room commands")
        if (!context.check("The table is a room before the step", freed)) return
        try {
            context.allowExcludedPlayers(tableId)
        } finally {
            withContext(NonCancellable) { exclude(tableId, emptySet()) }
        }
        context.openScreens()
        context.switchTileLabels()
        if (!context.check("A game is ready for the administration commands", context.ensureGameRunning())) return
        // 測試世界平常關閉指令回饋，這裡要檢查管理指令印在聊天中的回覆。
        if (!context.runCheckedCommand("gamerule sendCommandFeedback true")) return
        try {
            context.holdLocalTurn()?.use { context.listAndAbort(tableId) }
        } finally {
            withContext(NonCancellable) { context.runCommand("gamerule sendCommandFeedback false") }
        }
    }

    /**
     * 先解除一位、再解除全部排除。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.allowExcludedPlayers(tableId: Uuid) {
        exclude(tableId, setOf(FIRST_PLAYER, SECOND_PLAYER))
        AutotestRuntime.clearChat()
        val suggested = commandSuggestions("mahjongcraft room allow ")
        check("The excluded players are suggested", listOf(FIRST_PLAYER, SECOND_PLAYER).all { "mahjongcraft room allow $it" in suggested }, suggested.toString())

        runCommand("mahjongcraft room allow $FIRST_PLAYER")
        check("One player is allowed back", waitUntil { excluded(tableId) == setOf(SECOND_PLAYER) }, excluded(tableId).toString())
        check("The chat names the allowed player", waitForMessage(MinecraftMessageKeys.REJOIN_ALLOWED))

        runCommand("mahjongcraft room allow all")
        check("Everyone is allowed back", waitUntil { excluded(tableId).isEmpty() }, excluded(tableId).toString())
        check("The chat confirms that everyone is allowed", waitForMessage(MinecraftMessageKeys.REJOIN_ALLOWED_FOR_ALL))
    }

    /** 以指令開啟主題畫面與 HUD 位置編輯器。 */
    private suspend fun AutotestContext.openScreens() {
        openScreen("theme", "ThemeScreen")
        openScreen("hud_layout", "MahjongHudLayoutEditorScreen")
    }

    /**
     * 以指令開啟一個畫面，之後關閉。
     *
     * @param subcommand 子指令。
     * @param screenName 預期畫面的類別名稱。
     */
    private suspend fun AutotestContext.openScreen(subcommand: String, screenName: String) {
        runClientCommand("mahjongcraft_client $subcommand screen")
        check("/mahjongcraft_client $subcommand screen opens its screen", waitUntil { client.screen?.javaClass?.simpleName == screenName }, client.screen?.javaClass?.name)
        client.setScreen(null)
    }

    /** 標籤開關設成指定狀態，重複設定時說明沒有改變。之後還原設定。 */
    private suspend fun AutotestContext.switchTileLabels() {
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val original = store.current
        try {
            runClientCommand("mahjongcraft_client label on")
            check("The labels are on", store.current.tileLabelsEnabled)
            AutotestRuntime.clearChat()
            runClientCommand("mahjongcraft_client label on")
            check("Turning the labels on twice says nothing changed", waitForMessage(MinecraftMessageKeys.CLIENT_SETTING_UNCHANGED))
            runClientCommand("mahjongcraft_client label off")
            check("The labels are off", !store.current.tileLabelsEnabled)
        } finally {
            store.save(original)
        }
    }

    /**
     * 列出並中止進行中的對局。對局停在本人的回合，不會在檢查途中自己結束。
     *
     * @param tableId 牌桌。
     */
    private suspend fun AutotestContext.listAndAbort(tableId: Uuid) {
        val matchId = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId)).matchId
        val position = AutotestTable.POSITION
        AutotestRuntime.clearChat()

        runCommand("mahjongcraft table list")
        val listed = waitForMessage(MinecraftMessageKeys.TABLE_LIST_LOCATION)
        val locations = AutotestRuntime.peekChat().flatMap { it.arguments(MinecraftMessageKeys.TABLE_LIST_LOCATION) }
        check("The list shows the table's position", listed && locations.any { it.first() == "${position.x}, ${position.y}, ${position.z}" }, locations.toString())

        val command = "mahjongcraft table abort ${position.x}_${position.y}_${position.z}"
        val suggested = commandSuggestions("mahjongcraft table abort ")
        if (!check("The table is suggested", command in suggested, suggested.toString())) return
        runCommand(command)
        check("The aborted match returns to the room", awaitMatchReturn(tableId, matchId))
        check("The chat says an administrator aborted the match", waitForMessage(MinecraftMessageKeys.GAME_ABORT_REASON_ADMINISTRATOR))
        check("The administrator is told that the match was aborted", waitForMessage(MinecraftMessageKeys.TABLE_ABORTED))
    }

    /**
     * 等聊天出現使用 [key] 翻譯的訊息。
     *
     * @param key 翻譯鍵。
     * @return 出現時為 true。
     */
    private suspend fun AutotestContext.waitForMessage(key: String): Boolean = waitUntil { AutotestRuntime.peekChat().any { it.hasKey(key) } }

    /**
     * 直接寫入房間的排除名單。排除真人需要第二位連線的玩家，所以不經過剔除流程。
     *
     * @param tableId 牌桌。
     * @param playerIds 要排除的玩家，取代原本的名單。
     */
    private suspend fun exclude(tableId: Uuid, playerIds: Set<Uuid>) {
        AutotestWorldServices.services().roomRepository.update(tableId) { room ->
            room?.copy(admission = room.admission.copy(excludedParticipants = playerIds.associateBy(RoomParticipantIdentity::player))) to Unit
        }
    }

    /**
     * 房間目前排除的玩家。
     *
     * @param tableId 牌桌。
     * @return 被排除的成員編號。
     */
    private suspend fun excluded(tableId: Uuid): Set<Uuid> = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.admission?.excludedParticipants?.values.orEmpty().toSet()

    /** 這一步開始前中止對局使用的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_commands"

    /** 第一位被排除的玩家，沒有上線過，所以指令以識別碼指定。 */
    private val FIRST_PLAYER = Uuid.parse("00000000-0000-4000-8000-00000000c001")

    /** 第二位被排除的玩家。 */
    private val SECOND_PLAYER = Uuid.parse("00000000-0000-4000-8000-00000000c002")
}
