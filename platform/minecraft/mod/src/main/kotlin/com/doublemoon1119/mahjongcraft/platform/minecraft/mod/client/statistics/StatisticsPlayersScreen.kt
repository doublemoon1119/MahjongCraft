package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsAccessDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayerRowDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomExcludedParticipantRowLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.SearchableRowsScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import kotlin.uuid.Uuid

/**
 * 選擇要查看哪一位玩家的對局數據。先列出線上玩家，輸入名稱後也列出離線玩家。沒有公開或還沒有對局數據的玩家留在清單中並顯示原因。
 *
 * @param parent 關閉後返回的畫面。
 * @property controller 玩家清單的查詢。
 * @property face 以左上角與邊長繪製玩家頭像。
 * @property view 開啟一位玩家的對局數據。
 */
internal class StatisticsPlayersScreen(
    parent: Screen,
    private val controller: StatisticsPlayersController,
    private val face: (GuiCanvas, Uuid, Int, Int, Int) -> Unit,
    private val view: (StatisticsPlayerRowDto) -> Unit,
) : SearchableRowsScreen<StatisticsPlayerRowDto>(
    title = Component.translatable(MinecraftStatisticsScreenKeys.SEARCH_TITLE),
    parent = parent,
    searchHint = Component.translatable(MinecraftStatisticsScreenKeys.SEARCH_HINT),
    maximumSearchLength = MAX_SEARCH_LENGTH,
    leaveKey = MinecraftHistoryScreenKeys.BACK,
) {
    /** 最近送出查詢的文字。還沒查詢過時為 null。 */
    private var searched: String? = null

    /** 目前列出的查詢進度，改變時重建可見列。 */
    private var shownStatus: HistoryBrowseStatus? = null

    /** 重新開啟時以目前的文字再查詢，反映離開期間改變的公開範圍。 */
    override fun added() {
        super.added()
        searched = null
    }

    override fun loadItems(): List<StatisticsPlayerRowDto> {
        val text = query.trim()
        if (text != searched) {
            searched = text
            controller.search(text)
        }
        shownStatus = controller.status
        return controller.players
    }

    override fun createRowButton(item: StatisticsPlayerRowDto, rowTop: Int): Button {
        val button = RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftStatisticsScreenKeys.SEARCH_VIEW)) { view(item) }.dimensions(
            x = left + listWidth - ROW_BUTTON_WIDTH - ROW_BUTTON_INSET,
            y = rowTop + (ROW_HEIGHT - ROW_GAP - FormScreenLayout.BUTTON_HEIGHT) / 2,
            width = ROW_BUTTON_WIDTH,
            height = FormScreenLayout.BUTTON_HEIGHT,
        ).build()
        button.active = item.hasMatches
        noteKey(item)?.let { button.setTooltip(Tooltip.create(Component.translatable(it))) }
        return button
    }

    override fun emptyTextKey(): String {
        val status = shownStatus
        return when {
            status is HistoryBrowseStatus.Failed -> status.reason.statisticsTranslationKey
            status != HistoryBrowseStatus.Ready -> MinecraftHistoryScreenKeys.LOADING
            query.isBlank() -> MinecraftStatisticsScreenKeys.SEARCH_EMPTY
            else -> MinecraftStatisticsScreenKeys.SEARCH_NO_RESULTS
        }
    }

    override fun tick() {
        super.tick()
        if (controller.status != shownStatus) refreshRows()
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
                color = CardBackground.NEUTRAL_COLOR,
            )
            val faceTop = RoomExcludedParticipantRowLayout.faceTop(y)
            face(context, Uuid.parse(player.playerId), left + FACE_LEFT, faceTop, RoomExcludedParticipantRowLayout.FACE_SIZE)
            val note = noteKey(player)?.let { Component.translatable(it) }
            val nameTop = if (note == null) {
                faceTop + (RoomExcludedParticipantRowLayout.FACE_SIZE - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2
            } else {
                RoomExcludedParticipantRowLayout.nameTop(y)
            }
            val nameColor = if (player.hasMatches) NAME_COLOR else DETAIL_COLOR
            context.drawString(font, fitClientText(font, Component.literal(player.name), textWidth), left + TEXT_LEFT, nameTop, nameColor)
            note?.let { context.drawString(font, fitClientText(font, it, textWidth), left + TEXT_LEFT, RoomExcludedParticipantRowLayout.uuidTop(y), DETAIL_COLOR) }
        }
    }

    /**
     * 名稱下方的說明。
     *
     * @param player 玩家。
     * @return 語言鍵。公開而且可以查看時為 null。
     */
    private fun noteKey(player: StatisticsPlayerRowDto): String? = when {
        player.access == null -> MinecraftStatisticsScreenKeys.SEARCH_PRIVATE
        !player.hasMatches -> MinecraftStatisticsScreenKeys.SEARCH_NO_DATA
        player.access == StatisticsAccessDto.ADMIN -> MinecraftStatisticsScreenKeys.SEARCH_PRIVATE
        player.access == StatisticsAccessDto.SHARED -> MinecraftStatisticsScreenKeys.VIEWING_SHARED
        else -> null
    }

    /**
     * 自動測試用：輸入搜尋文字。
     *
     * @param text 名稱的一部分。
     */
    internal fun automationSearch(text: String) = enterSearch(text)

    /** 自動測試用：查詢完成後的玩家。還在查詢時為 null。 */
    internal fun automationPlayers(): List<StatisticsPlayerRowDto>? = controller.players.takeIf { controller.status == HistoryBrowseStatus.Ready }

    /** 畫面的固定尺寸。 */
    private companion object {
        /** 查看按鈕的寬度。 */
        const val ROW_BUTTON_WIDTH: Int = 56

        /** 查看按鈕與列右緣的距離。 */
        const val ROW_BUTTON_INSET: Int = 6

        /** 搜尋文字的長度上限。 */
        const val MAX_SEARCH_LENGTH: Int = 64
    }
}
