package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollbarLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.InvitablePlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.filterInvitablePlayers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.tickCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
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
 * @property parent 關閉後返回的房間畫面。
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
    private val parent: Screen,
    private val readRoom: () -> RoomSnapshot?,
    private val onlinePlayers: () -> List<InvitablePlayer>,
    private val selfId: Uuid?,
    private val face: (GuiGraphics, Uuid, Int, Int, Int) -> Unit,
    private val obstacles: () -> Map<Uuid, RoomInvitationObstacle>?,
    private val replies: (Uuid) -> Int,
    private val request: (Uuid?) -> Unit,
    private val clock: MonotonicClock,
) : MahjongScreen(Component.translatable(MinecraftRoomScreenKeys.INVITE)) {
    /** 清單的捲動狀態。 */
    private val scroll = ScrollState()

    /** 重新配置畫面時保留的搜尋文字。 */
    private var query = ""

    /** 目前列出的玩家。 */
    private var players = emptyList<InvitablePlayer>()

    /** 目前列出的狀態，與伺服器的回覆不同時重建可見列。 */
    private var shownObstacles: Map<Uuid, RoomInvitationObstacle>? = null

    /** 已按下邀請、還沒收到這次邀請的回覆的玩家。 */
    private val waiting = mutableMapOf<Uuid, PendingInvitation>()

    /** 下一次重新查詢的時間。 */
    private var nextRefresh = Duration.ZERO

    /** 可見列的邀請按鈕。 */
    private val rowButtons = mutableListOf<Button>()

    /** 搜尋欄。清單更新時保留焦點與游標。 */
    private lateinit var search: EditBox

    /** 內容寬度、底部按鈕列與捲軸位置沿用設定頁版面。 */
    private val frame: FormScreenLayout
        get() = FormScreenLayout(windowWidth = width, windowHeight = height, hasPageSwitch = false, hasRuleRow = false, hasTabs = false)

    /** 清單寬度。 */
    private val listWidth: Int get() = frame.contentWidth

    /** 清單左界。 */
    private val left: Int get() = frame.contentLeft

    /** 清單上界，位於搜尋欄下方。 */
    private val top: Int get() = SEARCH_Y + FormScreenLayout.BUTTON_HEIGHT + CONTROL_GAP

    /** 清單下界，在底部按鈕列上方。 */
    private val bottom: Int get() = frame.fieldsBottom.coerceAtLeast(top)

    /** 能完整放進可用高度的列數。 */
    private val rows: Int get() = (bottom - top) / ROW_HEIGHT

    /** 捲動輸入與繪製共用的幾何。 */
    private val scrollbar: ScrollbarLayout
        get() = ScrollbarLayout(top, bottom, players.size, rows, scroll.index, minOf(VerticalScrollbar.MINIMUM_THUMB_HEIGHT, (bottom - top).coerceAtLeast(0)))

    override fun init() {
        val hint = Component.translatable(MinecraftRoomScreenKeys.INVITE_SEARCH)
        search = EditBox(font, left + 1, SEARCH_Y + 1, listWidth - 2, FormScreenLayout.BUTTON_HEIGHT - 2, hint)
        search.setMaxLength(MAX_SEARCH_LENGTH)
        search.setValue(query)
        search.setHint(hint)
        search.setResponder {
            query = it
            scroll.reset()
            refreshRows()
        }
        addRenderableWidget(search)
        val footer = frame.footer(buttonCount = FOOTER_SLOTS)
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftRoomScreenKeys.DONE)) { onClose() }
                .dimensions(footer.buttonX(FOOTER_SLOTS - 1), frame.footerY, footer.buttonWidth(FOOTER_SLOTS - 1), FormScreenLayout.BUTTON_HEIGHT).build(),
        )
        refreshRows()
    }

    /** 依玩家清單、搜尋文字與伺服器的回覆重建可見列，保留搜尋焦點。 */
    private fun refreshRows() {
        rowButtons.forEach(::removeWidget)
        rowButtons.clear()
        players = filterInvitablePlayers(onlinePlayers(), selfId, query)
        val current = obstacles()
        shownObstacles = current
        scroll.clamp((players.size - rows).coerceAtLeast(0))
        visiblePlayers().forEachIndexed { index, player ->
            val button = RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftRoomScreenKeys.INVITE_SEND)) {
                waiting[player.id] = PendingInvitation(replies = replies(player.id), deadline = clock.now() + REPLY_TIMEOUT)
                request(player.id)
                refreshRows()
            }.dimensions(
                x = left + listWidth - ROW_BUTTON_WIDTH - ROW_BUTTON_INSET,
                y = top + index * ROW_HEIGHT + (ROW_HEIGHT - ROW_GAP - FormScreenLayout.BUTTON_HEIGHT) / 2,
                width = ROW_BUTTON_WIDTH,
                height = FormScreenLayout.BUTTON_HEIGHT,
            ).build().also { button ->
                val obstacle = current?.get(player.id)
                button.active = current != null && obstacle == null && player.id !in waiting
                obstacle?.let { button.tooltip = Tooltip.create(Component.translatable(it.translationKey)) }
            }
            rowButtons += addRenderableWidget(button)
        }
    }

    /** @return 目前捲動位置看得到的玩家。 */
    private fun visiblePlayers(): List<InvitablePlayer> = players.drop(scroll.index).take(rows)

    /** @return 仍是房主而且房間還有空位時為 true。 */
    private fun canInvite(): Boolean {
        val room = readRoom() ?: return false
        return room.isHost && room.playerIds.size < room.gameConfig.ruleConfig.maxPlayers
    }

    override fun tick() {
        search.tickCursor()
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
        if (answered || obstacles() != shownObstacles || filterInvitablePlayers(onlinePlayers(), selfId, query) != players) refreshRows()
    }

    override fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        ScreenRendering.title(context, font, title, width)
        val textWidth = listWidth - TEXT_LEFT - ROW_BUTTON_WIDTH - ROW_BUTTON_INSET * 2
        visiblePlayers().forEachIndexed { index, player ->
            val y = top + index * ROW_HEIGHT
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
            context.drawString(font, fitClientText(font, Component.literal(player.name), textWidth), left + TEXT_LEFT, nameTop, if (obstacle == null) NAME_COLOR else REASON_COLOR)
            obstacle?.let {
                context.drawString(
                    font,
                    fitClientText(font, Component.translatable(it.translationKey), textWidth),
                    left + TEXT_LEFT,
                    RoomExcludedParticipantRowLayout.uuidTop(y),
                    REASON_COLOR,
                )
            }
        }
        if (players.isEmpty()) {
            val key = if (query.isBlank()) MinecraftRoomScreenKeys.INVITE_EMPTY else MinecraftRoomScreenKeys.INVITE_NO_RESULTS
            context.drawCenteredString(font, Component.translatable(key), width / 2, top + EMPTY_TEXT_OFFSET, REASON_COLOR)
        }
        val bar = scrollbar
        if (bar.maximumScroll > 0 && rows > 0) VerticalScrollbar.render(context, frame.scrollbarLeft, bar)
        renderWidgets(context, mouseX, mouseY, delta)
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (mouseY >= top && mouseY < bottom && scroll.scrollBy(amount, scrollbar.maximumScroll)) {
            refreshRows()
            return true
        }
        return super.mouseWheelScrolled(mouseX, mouseY, amount)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val barLeft = frame.scrollbarLeft
        val overBar = mouseX >= barLeft - FormScreenLayout.SCROLLBAR_HIT_PADDING &&
            mouseX < barLeft + VerticalScrollbar.WIDTH + FormScreenLayout.SCROLLBAR_HIT_PADDING &&
            mouseY >= top &&
            mouseY < bottom
        if (button == 0 && rows > 0 && scrollbar.maximumScroll > 0 && overBar) {
            scroll.beginDrag(mouseY, scrollbar)
            refreshRows()
            return true
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (button == 0 && scroll.dragging) {
            if (scroll.dragTo(mouseY, scrollbar)) refreshRows()
            return true
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    /** 結束清單的捲軸拖曳。 */
    override fun endPointerDrags() {
        scroll.endDrag()
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0) scroll.endDrag()
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    override fun isPauseScreen(): Boolean = false

    /**
     * 等待回覆的一次邀請。
     *
     * @property replies 按下時已收到的回覆次數。
     * @property deadline 不再等待的時間。
     */
    private data class PendingInvitation(val replies: Int, val deadline: Duration)

    /** 畫面的固定尺寸、重新查詢間隔與等待上限。 */
    private companion object {
        /** 搜尋欄與清單之間的距離。 */
        const val CONTROL_GAP: Int = 6

        /** 搜尋欄的上界。 */
        const val SEARCH_Y: Int = FormScreenLayout.TITLE_BOTTOM

        /** 相鄰兩列上界之間的距離。 */
        const val ROW_HEIGHT: Int = RoomExcludedParticipantRowLayout.ROW_HEIGHT

        /** 兩列底色之間的空隙。 */
        const val ROW_GAP: Int = 4

        /** 頭像與列左緣的距離。 */
        const val FACE_LEFT: Int = 4

        /** 文字與列左緣的距離。 */
        const val TEXT_LEFT: Int = 36

        /** 邀請按鈕的寬度。 */
        const val ROW_BUTTON_WIDTH: Int = 56

        /** 邀請按鈕與列右緣的距離。 */
        const val ROW_BUTTON_INSET: Int = 6

        /** 清單沒有玩家時，說明文字與清單上界的距離。 */
        const val EMPTY_TEXT_OFFSET: Int = 16

        /** 搜尋文字的長度上限。 */
        const val MAX_SEARCH_LENGTH: Int = 64

        /** 底部按鈕列的格數。完成固定在最右一格。 */
        const val FOOTER_SLOTS: Int = 4

        /** 名稱的顏色。 */
        const val NAME_COLOR: Int = 0xFFFFFF

        /** 原因與說明的顏色。 */
        const val REASON_COLOR: Int = 0xA0A0A0

        /** 重新查詢不能邀請的玩家的間隔。 */
        val REFRESH_INTERVAL: Duration = 2.seconds

        /** 等待邀請回覆的上限。伺服器略過太頻繁的要求時沒有回覆，之後可以再按一次。 */
        val REPLY_TIMEOUT: Duration = 5.seconds
    }
}
