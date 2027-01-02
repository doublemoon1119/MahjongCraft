package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.InvitablePlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.filterInvitablePlayers
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 房主邀請線上玩家的畫面。
 *
 * - 列出線上玩家，可以依名稱搜尋。不能邀請的玩家留在原位並顯示原因。能不能邀請以伺服器的回覆為準，畫面開著時定期重新查詢。
 * - 不再是房主、房間消失或已滿時回到房間畫面。
 *
 * @param parent 關閉後返回的房間畫面。
 * @property readRoom 目前已授權的房間快照。
 * @property onlinePlayers 玩家清單上的線上玩家。
 * @property selfId 本地玩家。
 * @property face 以左上角與邊長繪製玩家頭像。
 * @property obstacles 不能邀請的玩家與原因。還沒收到伺服器的回覆時為 null。
 * @property replies 伺服器處理完對這位玩家的邀請並回覆的次數。
 * @property request 送出邀請。null 時只查詢不能邀請的玩家。
 * @property clock 計算重新查詢間隔的時鐘。
 */
internal class RoomInviteScreen(
    parent: Screen,
    private val readRoom: () -> RoomSnapshot?,
    private val onlinePlayers: () -> List<InvitablePlayer>,
    private val selfId: Uuid?,
    private val face: (GuiCanvas, Uuid, Int, Int, Int) -> Unit,
    private val obstacles: () -> Map<Uuid, RoomInvitationObstacle>?,
    private val replies: (Uuid) -> Int,
    private val request: (Uuid?) -> Unit,
    private val clock: MonotonicClock,
) : SearchableRowsScreen<InvitablePlayer>(
    title = Component.translatable(MinecraftRoomScreenKeys.INVITE),
    parent = parent,
    searchHint = Component.translatable(MinecraftRoomScreenKeys.INVITE_SEARCH),
    maximumSearchLength = MAX_SEARCH_LENGTH,
) {
    /** 目前列出的狀態，與伺服器的回覆不同時重建可見列。 */
    private var shownObstacles: Map<Uuid, RoomInvitationObstacle>? = null

    /** 已按下邀請、還沒收到這次邀請的回覆的玩家。 */
    private val waiting = mutableMapOf<Uuid, PendingInvitation>()

    /** 下一次重新查詢的時間。 */
    private var nextRefresh = Duration.ZERO

    override fun loadItems(): List<InvitablePlayer> {
        shownObstacles = obstacles()
        return filterInvitablePlayers(onlinePlayers(), selfId, query)
    }

    override fun createRowButton(item: InvitablePlayer, rowTop: Int): Button {
        val current = shownObstacles
        val obstacle = current?.get(item.id)
        val button = RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftRoomScreenKeys.INVITE_SEND)) {
            waiting[item.id] = PendingInvitation(replies = replies(item.id), deadline = clock.now() + REPLY_TIMEOUT)
            request(item.id)
            refreshRows()
        }.dimensions(
            x = left + listWidth - ROW_BUTTON_WIDTH - ROW_BUTTON_INSET,
            y = rowTop + (ROW_HEIGHT - ROW_GAP - FormScreenLayout.BUTTON_HEIGHT) / 2,
            width = ROW_BUTTON_WIDTH,
            height = FormScreenLayout.BUTTON_HEIGHT,
        ).build()
        button.active = current != null && obstacle == null && item.id !in waiting
        obstacle?.let { button.setTooltip(Tooltip.create(Component.translatable(it.translationKey))) }
        return button
    }

    override fun emptyTextKey(): String = if (query.isBlank()) MinecraftRoomScreenKeys.INVITE_EMPTY else MinecraftRoomScreenKeys.INVITE_NO_RESULTS

    /** @return 仍是房主而且房間還有空位時為 true。 */
    private fun canInvite(): Boolean {
        val room = readRoom() ?: return false
        return room.isHost && room.playerIds.size < room.gameConfig.ruleConfig.maxPlayers
    }

    override fun tick() {
        super.tick()
        if (!canInvite()) {
            onClose()
            return
        }
        val now = clock.now()
        if (now >= nextRefresh) {
            nextRefresh = now + REFRESH_INTERVAL
            request(null)
        }
        val answered = waiting.entries.removeAll { (id, pending) -> replies(id) != pending.replies || now >= pending.deadline }
        if (answered || obstacles() != shownObstacles || filterInvitablePlayers(onlinePlayers(), selfId, query) != items) refreshRows()
    }

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val textWidth = listWidth - TEXT_LEFT - ROW_BUTTON_WIDTH - ROW_BUTTON_INSET * 2
        renderRows(context, mouseX, mouseY, delta) { player, y ->
            context.fillBackground(
                background = InterfaceBackground.CARD,
                left = left,
                top = y,
                right = left + listWidth,
                bottom = y + ROW_HEIGHT - ROW_GAP,
                color = CardBackground.COLOR,
            )
            face(context, player.id, left + FACE_LEFT, RoomExcludedParticipantRowLayout.faceTop(y), RoomExcludedParticipantRowLayout.FACE_SIZE)
            val obstacle = shownObstacles?.get(player.id)
            val nameTop = if (obstacle == null) {
                RoomExcludedParticipantRowLayout.faceTop(y) + (RoomExcludedParticipantRowLayout.FACE_SIZE - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2
            } else {
                RoomExcludedParticipantRowLayout.nameTop(y)
            }
            context.drawString(font, fitClientText(font, Component.literal(player.name), textWidth), left + TEXT_LEFT, nameTop, if (obstacle == null) NAME_COLOR else DETAIL_COLOR)
            obstacle?.let {
                context.drawString(
                    font = font,
                    text = fitClientText(font, Component.translatable(it.translationKey), textWidth),
                    x = left + TEXT_LEFT,
                    y = RoomExcludedParticipantRowLayout.uuidTop(y),
                    color = DETAIL_COLOR,
                )
            }
        }
    }

    /**
     * 等待回覆的一次邀請。
     *
     * @property replies 按下時已收到的回覆次數。
     * @property deadline 不再等待的時間。
     */
    private data class PendingInvitation(val replies: Int, val deadline: Duration)

    /** 畫面的固定尺寸、重新查詢間隔與等待上限。 */
    private companion object {
        /** 邀請按鈕的寬度。 */
        const val ROW_BUTTON_WIDTH: Int = 56

        /** 邀請按鈕與列右緣的距離。 */
        const val ROW_BUTTON_INSET: Int = 6

        /** 搜尋文字的長度上限。 */
        const val MAX_SEARCH_LENGTH: Int = 64

        /** 重新查詢不能邀請的玩家的間隔。 */
        val REFRESH_INTERVAL: Duration = 2.seconds

        /** 等待邀請回覆的上限。伺服器略過太頻繁的要求時沒有回覆，之後可以再按一次。 */
        val REPLY_TIMEOUT: Duration = 5.seconds
    }
}
