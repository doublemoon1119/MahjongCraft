package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.hasKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.screenButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.botRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.restorePlayerRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.chatScreenWith
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.clickMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable.Companion.playerId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.commandToRun
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.Optional
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 房主邀請玩家，以及玩家以聊天欄的邀請加入房間。
 *
 * - 本機玩家是房主時，每個空位都是可以點擊的卡片，開啟的畫面可以邀請線上的機器人，邀請後那一列不能再按。加入 AI 後少一個空位。
 * - 機器人是房主時邀請本機玩家：不接收邀請時房主看得到原因；離牌桌太遠時點擊加入只告訴位置，走到桌邊再點同一則訊息就加入。
 * - 伺服器開放傳送時，本機玩家從地獄點擊邀請，加入房間並來到桌邊。
 * - 結束時本機玩家重新開房並恢復原本的設定，之後的步驟才能繼續使用這張牌桌。
 */
internal object AutotestRoomInvitationStep : AutotestStep {
    override val id: String = "room-invitation"

    /** 本機玩家會換到另一個維度，用戶端的世界跟著換掉。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = stepTable.tableId
        if (!context.check("The table is set up", tableId != null) || tableId == null) return
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest prepares a room for invitations"))) return
        val config = checkNotNull(botRoom(tableId)).gameConfig
        val bots = BOT_NAMES.map { name -> context.onServer { server -> AutotestBotPlayer.join(server, name) } }
        val serverConfig = AutotestWorldServices.services().configState.current
        try {
            if (!context.inviteFromScreen(tableId)) return
            if (!context.closeOwnRoom(tableId)) return
            if (!context.acceptBesideTable(tableId, bots[0])) return
            context.acceptWithTeleport(tableId, bots[1], serverConfig)
        } finally {
            withContext(NonCancellable) {
                context.client.setScreen(null)
                context.onServer { server -> AutotestWorldServices.services(server).configState.replace(serverConfig) }
                context.returnToOverworld()
                context.leaveRoom(tableId)
                context.onServer { bots.forEach(AutotestBotPlayer::leave) }
                context.check("The rooms of the bots are closed", context.waitUntil { botRoom(tableId)?.playerIds?.none { room -> bots.any { it.playerId() == room } } != false })
                context.restorePlayerRoom(tableId, config)
            }
        }
    }

    /**
     * 本機玩家重新開一間只有自己的房間，從空位邀請機器人並加入 AI。
     *
     * @param tableId 牌桌。
     * @return 每一步都成立時為 true。
     */
    private suspend fun AutotestContext.inviteFromScreen(tableId: Uuid): Boolean {
        if (!closeOwnRoom(tableId)) return false
        if (!goBesideTable()) return false
        send(RoomActionDto.Create(tableId.toString()))
        if (!check("The player opens a new room", waitUntil { botRoom(tableId)?.playerIds?.size == 1 })) return false
        val position = stepTable.position
        val player = checkNotNull(client.player)
        client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false))
        if (!check("The room screen opens", waitUntil { client.screen is RoomScreen })) return false
        val vacant = checkNotNull(botRoom(tableId)).gameConfig.ruleConfig.maxPlayers - 1
        if (!check("Every vacant seat is a card to invite players", waitUntil { buttons(MinecraftRoomScreenKeys.INVITE) == vacant }, "${buttons(MinecraftRoomScreenKeys.INVITE)} of $vacant")) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("vacant-seats")
        client.screen?.setFocused(screenButtons().first { it.message.usesKey(MinecraftRoomScreenKeys.INVITE) })
        screenshot("vacant-seat-highlighted")

        // 點在角落，確認整張卡片都能點擊。
        val seat = screenButtons().first { it.message.usesKey(MinecraftRoomScreenKeys.INVITE) }
        val clicked = client.screen?.pressMouseButton(seat.x + 1.0, seat.y + 1.0, 0) == true
        if (!check("The corner of a vacant seat is clicked", clicked)) return false
        if (!check("The vacant seat opens the list of players", waitForScreen("RoomInviteScreen"))) return false
        val listed = waitUntil { activeButtons(MinecraftRoomScreenKeys.INVITE_SEND) == BOT_NAMES.size }
        if (!check("The online players can be invited", listed, "${activeButtons(MinecraftRoomScreenKeys.INVITE_SEND)} players")) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("players")
        AutotestRuntime.clearChat()
        pressButton(MinecraftRoomScreenKeys.INVITE_SEND)
        check("The host is told that the invitation was sent", waitUntil { messages(MinecraftMessageKeys.ROOM_INVITATION_SENT).size == 1 })
        val refused = waitUntil {
            // 等到伺服器的回覆，不是按下後暫時停用的狀態。
            val first = obstacles(checkNotNull(client.player).uuid.toKotlinUuid(), tableId)
            first.values.toList() == listOf(RoomInvitationObstacle.INVITED_RECENTLY) && activeButtons(MinecraftRoomScreenKeys.INVITE_SEND) == BOT_NAMES.size - 1
        }
        check("The invited player cannot be invited again at once", refused)
        waitTicks(REPLY_TICKS)
        screenshot("invited")

        if (!check("The list of players is closed", pressButton(MinecraftRoomScreenKeys.DONE) && waitUntil { client.screen is RoomScreen })) return false
        if (!check("Adding an AI is pressed", pressButton(MinecraftRoomScreenKeys.ADD_AI))) return false
        val added = waitUntil { botRoom(tableId)?.playerIds?.size == 2 && buttons(MinecraftRoomScreenKeys.INVITE) == vacant - 1 }
        return check("The AI takes a vacant seat", added)
    }

    /**
     * 機器人邀請本機玩家：先確認不接收邀請的設定，再從遠處點擊一次、走到桌邊再點擊同一則訊息。
     *
     * @param tableId 牌桌。
     * @param host 擔任房主的機器人。
     * @return 玩家加入又離開，而且機器人的房間已經關閉時為 true。
     */
    private suspend fun AutotestContext.acceptBesideTable(tableId: Uuid, host: ServerPlayer): Boolean {
        if (!hostRoom(tableId, host)) return false
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val original = store.current
        try {
            store.save(original.copy(roomInvitationsEnabled = false))
            check("The host sees that the player declines invitations", waitUntil { obstacles(host.playerId(), tableId)[playerId] == RoomInvitationObstacle.DECLINES_INVITATIONS })
            store.save(original.copy(roomInvitationsEnabled = true))
            if (!check("The player accepts invitations again", waitUntil { playerId !in obstacles(host.playerId(), tableId) })) return false
        } finally {
            store.save(original)
        }

        if (!teleport(x = FAR_X, y = GROUND_Y, z = FAR_Z, yaw = 0f, pitch = 0f)) return false
        val invitation = receiveInvitation(host) ?: return false
        check("The invitation offers to join without teleporting", invitation.hasKey(MinecraftMessageKeys.ROOM_INVITATION_JOIN))
        client.setScreen(chatScreenWith(""))
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("message", keepChat = true)
        if (!click(invitation)) return false
        check("A distant player is told where the table is", waitUntil { messages(MinecraftMessageKeys.ROOM_INVITATION_TOO_FAR).size == 1 })
        check("A distant player does not join", botRoom(tableId)?.playerIds == listOf(host.playerId()))

        if (!goBesideTable()) return false
        if (!click(invitation)) return false
        if (!check("The same invitation works beside the table", waitUntil { playerId in botRoom(tableId)?.playerIds.orEmpty() })) return false
        if (!leaveRoom(tableId)) return false
        onServer { AutotestBotPlayer.leave(host) }
        return check("The room closes when its host leaves", waitUntil { botRoom(tableId) == null })
    }

    /**
     * 伺服器開放傳送時，本機玩家在地獄接受邀請。
     *
     * @param tableId 牌桌。
     * @param host 擔任房主的機器人。
     * @param serverConfig 原本的伺服器設定。
     */
    private suspend fun AutotestContext.acceptWithTeleport(tableId: Uuid, host: ServerPlayer, serverConfig: MinecraftServerConfig) {
        if (!hostRoom(tableId, host)) return
        onServer { server -> AutotestWorldServices.services(server).configState.replace(serverConfig.copy(roomInvitationTeleportEnabled = true)) }
        // 地獄頂端基岩的上方一定有空間而且站得住。
        runCommand("execute in minecraft:the_nether run tp @s 0.5 128 0.5")
        if (!waitAcrossDimensions("The player is in the Nether") { inDimension(Level.NETHER) }) return
        val invitation = receiveInvitation(host) ?: return
        check("The invitation offers to teleport", invitation.hasKey(MinecraftMessageKeys.ROOM_INVITATION_TELEPORT_AND_JOIN))
        check("The invitation names the other dimension", "minecraft:overworld" in invitation.string, invitation.string)
        if (!click(invitation)) return
        val arrived = waitAcrossDimensions("The player arrives beside the table") {
            inDimension(Level.OVERWORLD) && checkNotNull(client.player).distanceToSqr(Vec3.atBottomCenterOf(stepTable.position)) < ARRIVAL_DISTANCE * ARRIVAL_DISTANCE
        }
        if (!arrived) return
        check("The teleported player is in the room", checkNotNull(client.player).uuid.toKotlinUuid() in botRoom(tableId)?.playerIds.orEmpty())
        waitForWorldRenderStart()
        screenshot("arrived")
    }

    /**
     * 機器人站到桌邊開房。
     *
     * @param tableId 牌桌。
     * @param host 機器人。
     * @return 房間裡只有機器人時為 true。
     */
    private suspend fun AutotestContext.hostRoom(tableId: Uuid, host: ServerPlayer): Boolean {
        val position = stepTable.position
        val created = onServer { server ->
            host.teleportTo(position.x + STANDING_DISTANCE, position.y.toDouble(), position.z + 0.5)
            AutotestServerTable.rooms(AutotestWorldServices.services(server)).createFromScreen(tableId, host)
        }
        if (!awaitJob("The room request of the bot finishes", created)) return false
        return check("The bot hosts a room", botRoom(tableId)?.playerIds == listOf(host.playerId()))
    }

    /**
     * 機器人以指令邀請本機玩家，等聊天欄出現邀請。
     *
     * @param host 擔任房主的機器人。
     * @return 邀請的訊息。沒有出現時為 null，失敗已記錄。
     */
    private suspend fun AutotestContext.receiveInvitation(host: ServerPlayer): Component? {
        AutotestRuntime.clearChat()
        val playerName = checkNotNull(client.player).scoreboardName
        onServer { server -> server.commands.performPrefixedCommand(host.createCommandSourceStack(), "mahjongcraft room invite $playerName") }
        check("The invitation arrives in the chat", waitUntil { messages(MinecraftMessageKeys.ROOM_INVITATION_RECEIVED).size == 1 })
        return messages(MinecraftMessageKeys.ROOM_INVITATION_RECEIVED).singleOrNull()
    }

    /**
     * 在聊天畫面點擊邀請的加入按鈕，之後關閉聊天畫面。
     *
     * @param invitation 邀請的訊息。
     * @return 找到按鈕並點擊時為 true。
     */
    private fun AutotestContext.click(invitation: Component): Boolean {
        val style = invitation.visit({ style, _ -> Optional.of(style).filter { it.clickEvent?.commandToRun != null } }, Style.EMPTY).orElse(null)
        if (!check("The invitation has a button", style != null)) return false
        val chat = chatScreenWith("")
        client.setScreen(chat)
        val clicked = chat.clickMessage(style)
        client.setScreen(null)
        return check("The button of the invitation is clicked", clicked)
    }

    /**
     * 解散本機玩家的房間。沒有房間時不做事。
     *
     * @param tableId 牌桌。
     * @return 房間已經不在時為 true。
     */
    private suspend fun AutotestContext.closeOwnRoom(tableId: Uuid): Boolean {
        client.setScreen(null)
        if (!goBesideTable()) return false
        send(RoomActionDto.Disband(tableId.toString()))
        return check("The room of the player is closed", waitUntil { botRoom(tableId) == null })
    }

    /**
     * 本機玩家離開機器人的房間。不在房間時不做事。
     *
     * @param tableId 牌桌。
     * @return 已經不在房間時為 true。
     */
    private suspend fun AutotestContext.leaveRoom(tableId: Uuid): Boolean {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        if (playerId !in botRoom(tableId)?.playerIds.orEmpty()) return true
        send(RoomActionDto.Leave(tableId.toString()))
        return check("The player leaves the room", waitUntil { playerId !in botRoom(tableId)?.playerIds.orEmpty() })
    }

    /** 本機玩家不在主世界時回到桌邊，步驟中途失敗時也要讓之後的步驟在主世界進行。 */
    private suspend fun AutotestContext.returnToOverworld() {
        if (!inDimension(Level.OVERWORLD)) {
            val position = stepTable.position
            runCommand("execute in minecraft:overworld run tp @s ${position.x + 0.5} ${position.y} ${position.z + STANDING_DISTANCE}")
            waitAcrossDimensions("The player is back in the Overworld") { inDimension(Level.OVERWORLD) }
        }
        goBesideTable()
    }

    /** @return 本機玩家站到桌邊並看向牌桌時為 true。 */
    private suspend fun AutotestContext.goBesideTable(): Boolean {
        val position = stepTable.position
        return teleport(x = position.x + 0.5, y = position.y.toDouble(), z = position.z + STANDING_DISTANCE, yaw = -180f, pitch = 30f)
    }

    /**
     * 本機玩家是否已經在指定的維度，而且載入畫面結束。
     *
     * @param dimension 維度。
     * @return 已經在其中時為 true。
     */
    private fun AutotestContext.inDimension(dimension: ResourceKey<Level>): Boolean = client.level?.dimension() == dimension && client.player?.level() === client.level && client.screen == null

    /**
     * 伺服器回答的、房主目前不能邀請的玩家。
     *
     * @param hostId 房主。
     * @param tableId 牌桌。
     * @return 玩家與原因。
     */
    private suspend fun obstacles(hostId: Uuid, tableId: Uuid): Map<Uuid, RoomInvitationObstacle> = AutotestWorldServices.services().roomInvitations
        .handle(hostId, RoomInvitationRequestDto(tableId.toString(), invitedPlayerId = null))
        ?.obstacles.orEmpty().mapKeys { Uuid.parse(it.key) }

    /**
     * 聊天欄中使用 [key] 翻譯的訊息。
     *
     * @param key 翻譯鍵。
     * @return 依出現順序的訊息。
     */
    private fun messages(key: String): List<Component> = AutotestRuntime.peekChat().filter { it.hasKey(key) }

    /**
     * 目前畫面中文字使用 [key] 的按鈕數。
     *
     * @param key 翻譯鍵。
     * @return 按鈕數。
     */
    private fun AutotestContext.buttons(key: String): Int = screenButtons().count { it.message.usesKey(key) }

    /**
     * 目前畫面中文字使用 [key] 而且可以按的按鈕數。
     *
     * @param key 翻譯鍵。
     * @return 按鈕數。
     */
    private fun AutotestContext.activeButtons(key: String): Int = screenButtons().count { it.active && it.message.usesKey(key) }

    /**
     * 本機玩家送出房間操作。
     *
     * @param action 操作。
     */
    private fun send(action: RoomActionDto) = MahjongChannels.roomAction.sendToServer(GlobalContext.get().get<NetworkJson>(), action)

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_room_invitation"

    /** 依序擔任房主的機器人。同一位房主 30 秒內不能再邀請同一位玩家，所以兩次邀請由不同的機器人發出。 */
    private val BOT_NAMES = listOf("MahjongHost1", "MahjongHost2")

    /** 玩家與機器人站在離牌桌中心多遠。 */
    private const val STANDING_DISTANCE = 3.5

    /** 傳送後離牌桌最多多遠。 */
    private const val ARRIVAL_DISTANCE = 5.0

    /** 離牌桌太遠的位置。 */
    private const val FAR_X = 40.5

    /** 離牌桌太遠的位置。 */
    private const val FAR_Z = 40.5

    /** 測試世界地面的高度。 */
    private const val GROUND_Y = -60.0

    /** 等伺服器的回覆畫到畫面上的刻數，只影響截圖時機。 */
    private const val REPLY_TICKS = 20
}
