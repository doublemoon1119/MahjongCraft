package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.ExcludedParticipantIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 房主管理暫時排除者的可搜尋清單。只送解除請求，更新以伺服器快照為準。
 *
 * @param parent 關閉後返回的房間畫面。
 * @property readRoom 目前已授權的房間快照。
 * @property name 既有的成員名稱解析。
 * @property face 繪製 FACE 或原有備援，不顯示模型預覽。
 * @property allow 送出個別解除請求。
 * @property allowAll 送出一次解除全部請求。
 * @property clock 與其他客戶端等待流程共用的暫停感知時鐘。
 */
internal class RoomExcludedParticipantsScreen(
    parent: Screen,
    private val readRoom: () -> RoomSnapshot?,
    private val name: (Uuid) -> Component,
    private val face: (GuiCanvas, Uuid, Int, Int, Int) -> Unit,
    private val allow: (Uuid) -> Unit,
    private val allowAll: () -> Unit,
    private val clock: MonotonicClock,
) : SearchableRowsScreen<Uuid>(
    title = Component.translatable(MinecraftRoomScreenKeys.EXCLUDED_PARTICIPANTS),
    parent = parent,
    searchHint = Component.translatable(MinecraftRoomScreenKeys.EXCLUDED_SEARCH),
    maximumSearchLength = MAX_SEARCH_LENGTH,
) {
    /** 目前已授權的完整名單。 */
    private var entries = emptyList<Uuid>()

    /** 已解析的名稱。等待解除確認時保留，直到名單移除或請求逾時。 */
    private var labels = emptyMap<Uuid, String>()

    /** 名稱以外的身分資訊，不猜測未公開的實體。 */
    private var identities = emptyMap<Uuid, ExcludedParticipantIdentity>()

    /** 個別操作的等待期限。收到權威更新或逾時後才解除等待。 */
    private val pending = mutableMapOf<Uuid, Duration>()

    /** 等待中不能重複送出全部解除。 */
    private lateinit var clearAll: Button

    override fun addFooterButtons(frame: FormScreenLayout) {
        val footer = frame.footer(buttonCount = FOOTER_SLOTS)
        clearAll = addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftRoomScreenKeys.ALLOW_ALL_REJOINING)) { confirmClearAll() }
                .dimensions(footer.buttonX(0), frame.footerY, footer.buttonWidth(0), FormScreenLayout.BUTTON_HEIGHT).build(),
        )
    }

    /** 重建可見列，並更新能不能全部解除。 */
    override fun refreshRows() {
        super.refreshRows()
        clearAll.active = entries.isNotEmpty() && pending.isEmpty()
    }

    /** 依權威名單、顯示名稱或 UUID 篩選。 */
    override fun loadItems(): List<Uuid> {
        val room = readRoom()?.takeIf { it.isHost }
        entries = room?.excludedPlayerIds.orEmpty()
        pending.keys.retainAll(entries.toSet())
        identities = if (room == null) {
            emptyMap()
        } else {
            entries.mapNotNull { id -> ExcludedParticipantIdentity.resolve(room, id)?.let { id to it } }.toMap()
        }
        val previousLabels = labels
        labels = entries.associateWith { id ->
            if (id in pending) previousLabels[id] ?: name(id).string else name(id).string
        }
        return entries.filter { id ->
            identities[id]?.matches(labels[id].orEmpty(), query) == true
        }
    }

    override fun createRowButton(item: Uuid, rowTop: Int): Button = RestartableMarqueeButtonWidget.builder(
        message = Component.translatable(MinecraftRoomScreenKeys.ALLOW_REJOINING).append(": ").append(Component.literal(labels[item].orEmpty())),
    ) {
        pending[item] = clock.now() + CONFIRMATION_TIMEOUT
        allow(item)
        refreshRows()
    }.dimensions(
        x = left + listWidth - FormScreenLayout.BUTTON_HEIGHT - ROW_BUTTON_INSET,
        y = rowTop + (ROW_HEIGHT - ROW_GAP - FormScreenLayout.BUTTON_HEIGHT) / 2,
        width = FormScreenLayout.BUTTON_HEIGHT,
        height = FormScreenLayout.BUTTON_HEIGHT,
    ).build().also {
        it.icon = PixelIcon.CROSS
        it.setTooltip(Tooltip.create(Component.translatable(MinecraftRoomScreenKeys.ALLOW_REJOINING)))
        it.active = item !in pending
    }

    override fun emptyTextKey(): String = if (entries.isEmpty()) MinecraftRoomScreenKeys.EXCLUDED_EMPTY else MinecraftRoomScreenKeys.EXCLUDED_NO_RESULTS

    /** 全部解除不受搜尋文字限制。確認後仍由伺服器檢查權限與最新名單。 */
    private fun confirmClearAll() {
        val confirmation = object : ConfirmScreen(
            { accepted ->
                if (accepted && readRoom()?.isHost == true) {
                    readRoom()?.excludedPlayerIds.orEmpty().forEach { pending[it] = clock.now() + CONFIRMATION_TIMEOUT }
                    allowAll()
                }
                gameClient?.setScreen(this@RoomExcludedParticipantsScreen)
            },
            Component.translatable(MinecraftRoomScreenKeys.ALLOW_ALL_REJOINING),
            Component.translatable(MinecraftRoomScreenKeys.ALLOW_ALL_CONFIRMATION),
        ) {
            override fun isPauseScreen(): Boolean = false
        }
        gameClient?.setScreen(confirmation)
    }

    override fun tick() {
        super.tick()
        val room = readRoom()
        if (room == null || !room.isHost) {
            onClose()
            return
        }
        val expired = pending.entries.removeAll { (id, deadline) -> id !in room.excludedPlayerIds || clock.now() >= deadline }
        if (room.excludedPlayerIds != entries || expired || entries.any { (it !in pending && labels[it] != name(it).string) || identities[it] != ExcludedParticipantIdentity.resolve(room, it) }) refreshRows()
    }

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val room = readRoom()
        if (room == null || !room.isHost) {
            onClose()
            return
        }
        // 網路快照可能在兩次 tick 之間更新，繪製前先移除已不在名單上的卡片。
        if (room.excludedPlayerIds != entries) refreshRows()
        renderRows(context, mouseX, mouseY, delta) { id, y ->
            val hovered = mouseX in left until left + listWidth && mouseY in y until y + ROW_HEIGHT - ROW_GAP
            context.fillBackground(
                background = if (hovered) InterfaceBackground.CARD_HOVER else InterfaceBackground.CARD,
                left = left,
                top = y,
                right = left + listWidth,
                bottom = y + ROW_HEIGHT - ROW_GAP,
                color = if (hovered) 0xA0404040.toInt() else 0x90202020.toInt(),
            )
            face(context, id, left + FACE_LEFT, RoomExcludedParticipantRowLayout.faceTop(y), RoomExcludedParticipantRowLayout.FACE_SIZE)
            context.drawString(font, fitClientText(font, Component.literal(labels[id].orEmpty()), listWidth - 70), left + TEXT_LEFT, RoomExcludedParticipantRowLayout.nameTop(y), NAME_COLOR)
            identities[id]?.let { identity ->
                val value = Component.translatable(MinecraftRoomScreenKeys.EXCLUDED_UUID, identity.id.toString())
                context.drawString(
                    font = font,
                    text = fitClientText(font, value, listWidth - 70),
                    x = left + TEXT_LEFT,
                    y = RoomExcludedParticipantRowLayout.uuidTop(y),
                    color = DETAIL_COLOR,
                )
            }
        }
        forEachVisibleRow { id, y ->
            if (mouseX in (left + TEXT_LEFT) until (left + listWidth - 28) && mouseY in (y + 17) until (y + 31)) {
                identities[id]?.let {
                    context.renderTooltip(
                        font = font,
                        text = Component.translatable(MinecraftRoomScreenKeys.EXCLUDED_UUID, it.id.toString()),
                        mouseX = mouseX,
                        mouseY = mouseY,
                    )
                }
            }
        }
    }

    /** 搜尋長度、按鈕位置與回覆等待上限。 */
    private companion object {
        /** 搜尋文字的長度上限。 */
        const val MAX_SEARCH_LENGTH: Int = 128

        /** 解除按鈕與列右緣的距離。 */
        const val ROW_BUTTON_INSET: Int = 4

        /** 只解除本地等待，不假裝伺服器已成功。 */
        val CONFIRMATION_TIMEOUT: Duration = 10.seconds
    }
}
