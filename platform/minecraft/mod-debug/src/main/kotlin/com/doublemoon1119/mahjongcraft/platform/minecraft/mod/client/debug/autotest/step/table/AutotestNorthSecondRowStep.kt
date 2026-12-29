package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.loadBotScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.openBotRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.overheadScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startBotMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3

/**
 * 三人日麻莊家角落最擠時的擺放：一位機器人玩家在另一張三人日麻牌桌坐莊，載入四本場、四組明槓、四張北已拔出、
 * 另外兩家也各有四組明槓的情境，本機玩家站在旁邊截圖。
 *
 * - 機器人坐在東側，左右兩邊都有人；空著的西側不會替莊家的角落讓出位置。
 * - 一排放不下副露與北，北改排到副露前方的第二排；截圖從莊家那一側的正上方與牌桌前上方各拍一張，另外正對莊家的資訊面板拍一張。
 * - 牌桌、房間與離線的機器人留在世界中，所以排在用到共用牌桌的步驟之後；之後的步驟不依賴這些留下的東西。
 */
internal object AutotestNorthSecondRowStep : AutotestStep {
    override val id: String = "north-second-row"

    override suspend fun run(context: AutotestContext) {
        val table = AutotestServerTable(rule = RiichiRuleModuleIds.THREE_PLAYER, botName = BOT_NAME, position = TABLE_POSITION, seedNumbers = listOf(1))
        val bot = context.onServer { server -> AutotestBotPlayer.join(server, BOT_NAME) }
        try {
            val tableId = context.onServer { table.place(bot) }
            if (!context.check("The bot places a three-player table", tableId != null)) return
            val id = checkNotNull(tableId)
            if (!context.check("The table location is registered", context.waitUntil { AutotestWorldServices.services().tableLocationRegistry.get(id) != null })) return
            if (!context.openBotRoom(table, bot, id)) return
            context.startBotMatch(table, bot, id, botSeat = MIDDLE_SEAT) ?: return
            if (!context.check("The opening presentation finishes", context.waitUntilIdle(id))) return
            if (!context.loadBotScenario(bot, SCENARIO_ID)) return
            if (!context.check("The scenario presentation finishes", context.waitUntilIdle(id))) return

            val standing = table.standingPosition
            if (!context.teleport(x = standing.x, y = standing.y, z = standing.z, yaw = 0f, pitch = 30f)) return
            val center = Vec3.atBottomCenterOf(TABLE_POSITION)
            context.screenshotFrom("north-second-row-top", eye = center.add(DEALER_SIDE_OFFSET, TOP_CAMERA_HEIGHT, 0.0), yaw = 0f, pitch = TOP_CAMERA_PITCH)
            context.overheadScreenshot("north-second-row-overhead", center)
            // 從莊家面板外側正對面板拍，看本場數與點棒圖示。
            context.screenshotFrom("north-second-row-dealer-panel", eye = center.add(PANEL_CAMERA_DISTANCE, PANEL_HEIGHT, 0.0), yaw = FACING_WEST_YAW, pitch = 0f)
        } finally {
            withContext(NonCancellable) { context.onServer { AutotestBotPlayer.leave(bot) } }
        }
    }

    /** 北改排第二排的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi_three_player/debug/north_second_row"

    /** 機器人玩家的名稱。 */
    private const val BOT_NAME = "MahjongBot2"

    /** 機器人牌桌的位置，離其他步驟的牌桌夠遠，互不干擾。 */
    private val TABLE_POSITION = BlockPos(24, -60, 18)

    /** 正上方鏡頭比牌桌控制方塊底部高多少格。 */
    private const val TOP_CAMERA_HEIGHT = 3.0

    /** 三人座位中左右都有人的那一個：東側。 */
    private const val MIDDLE_SEAT = 1

    /** 正上方鏡頭往莊家那一側（東方）偏移多少格，避開牌桌中央上方的局況顯示。 */
    private const val DEALER_SIDE_OFFSET = 1.0

    /** 正上方鏡頭的俯角，朝正下方。 */
    private const val TOP_CAMERA_PITCH = 90f

    /** 面板鏡頭往東離牌桌中心多遠：莊家面板在 3.1 格處，鏡頭再往外退。 */
    private const val PANEL_CAMERA_DISTANCE = 4.9

    /** 資訊面板比牌桌控制方塊底部高多少格。 */
    private const val PANEL_HEIGHT = 2.7

    /** 朝西（往牌桌中心）看的 yaw。 */
    private const val FACING_WEST_YAW = 90f
}
