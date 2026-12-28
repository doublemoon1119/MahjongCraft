package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status.HiddenTableCenterEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.KeyMapping
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 桌面中央的局況面板，使用不砌牌牆、寶牌指示牌放在桌子中央的日麻。
 *
 * - 面板的分數、莊家與輪到誰和伺服器上的對局一致。
 * - 中央有牌時先顯示牌。點牌改顯示文字並隱藏牌，再點桌面換回來，不會開啟房間畫面。
 * - 關閉面板時牌一直顯示，點桌面也不切換。
 */
internal object AutotestTableStatusStep : AutotestStep {
    override val id: String = "table-status"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatch(tableId))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        val configStore = GlobalContext.get().get<MahjongClientConfigStore>()
        val originalConfig = configStore.current
        try {
            val wallless = original.copy(
                ruleConfig = RiichiRuleConfig(transparentTiles = true, buildsWall = false, redDoraCount = 0),
                flowConfig = original.flowConfig.copy(timeControl = ActionTimeControl.VeryLong),
            )
            if (!context.applyRoomSettings(tableId, wallless, "The room plays without a wall")) return
            if (!context.check("A game is ready", context.ensureGameRunning())) return
            if (!context.loadLocalTurn()) return
            context.holdLocalTurn()?.use { context.checkPanel(tableId, configStore) }
        } finally {
            withContext(NonCancellable) {
                configStore.save(originalConfig)
                context.restoreRoom(tableId, original)
            }
        }
    }

    /** 載入固定牌面的情境，輪到本人出牌、寶牌指示牌在桌子中央。 */
    private suspend fun AutotestContext.loadLocalTurn(): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        if (!check("The scenario loads", answered && feedback.succeeded, feedback.failures.joinToString())) return false
        return check("The scenario presentation finishes", waitUntilTableIdle())
    }

    /** 輪到本人時檢查面板的內容與切換。 */
    private suspend fun AutotestContext.checkPanel(tableId: Uuid, configStore: MahjongClientConfigStore) {
        val state = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId)).tableState
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val seat = state.players.indexOfFirst { it.id == playerId }
        waitUntil { tableStatus(tableId)?.let { it.turnSeat == seat && it.centerEntityIds.isNotEmpty() } == true }
        val panel = tableStatus(tableId)
        if (!check("The panel is on the table", panel != null) || panel == null) return
        check("The panel shows every score", panel.seats.map { it.score } == state.players.map { it.score }, panel.seats.toString())
        check("The panel shows the dealer", panel.dealerSeat == state.dealerIndex, "${panel.dealerSeat}")
        check("The panel shows the local player's turn", panel.turnSeat == seat, "${panel.turnSeat}")

        val ids = panel.centerEntityIds
        val center = checkNotNull(client.level).entitiesForRendering().filter { it.uuid.toKotlinUuid() in ids }
        if (!check("The center tiles are at the table", ids.isNotEmpty() && center.size == ids.size, "${center.size} of ${ids.size}")) return
        check("The center tiles show first", center.none(HiddenTableCenterEntities::isHidden))
        client.setScreen(null)
        // 透明牌只透得出在它之前畫好的東西。
        val pass = GlobalContext.get().get<TableStatusPanelPass>()
        check("The panel is drawn before the tiles", waitUntil(CLICK_TICKS) { pass.drawnBeforeEntities(panel) })
        shootTableStatus("objects")

        val tile = center.first()
        val tabletop = Vec3.atBottomCenterOf(AutotestTable.POSITION).add(0.0, 1.0, 0.0)
        val eye = checkNotNull(client.player).eyePosition
        val beside = tabletop.add(Vec3(eye.x - tabletop.x, 0.0, eye.z - tabletop.z).normalize().scale(BESIDE_TILE))
        rightClick("a center tile", tile.boundingBox.center) { (it as? EntityHitResult)?.entity === tile }
        check("Clicking a center tile shows the text and hides the tiles", waitUntil(CLICK_TICKS) { center.all(HiddenTableCenterEntities::isHidden) })
        shootTableStatus("text")
        rightClick("the panel", beside) { it is BlockHitResult }
        check("Clicking the panel brings the tiles back", waitUntil(CLICK_TICKS) { center.none(HiddenTableCenterEntities::isHidden) })
        rightClick("the panel", beside) { it is BlockHitResult }
        check("Clicking the panel again shows the text", waitUntil(CLICK_TICKS) { center.all(HiddenTableCenterEntities::isHidden) })

        val config = configStore.current
        configStore.save(config.copy(presentationVisibility = config.presentationVisibility.copy(tableStatusEnabled = false)))
        check("Turning the panel off shows the tiles", waitUntil(CLICK_TICKS) { center.none(HiddenTableCenterEntities::isHidden) })
        rightClick("the panel", beside) { it is BlockHitResult }
        waitTicks(SCREEN_TICKS)
        check("Clicking the table does nothing while the panel is off", center.none(HiddenTableCenterEntities::isHidden))
        shootTableStatus("off")
        check("No click opened a screen", client.screen == null, client.screen?.javaClass?.name)
    }

    /**
     * 本人看向 [target]，選取對象符合後按下使用鍵，與玩家實際操作相同。之後還原視線。
     *
     * @param name 點擊對象的名稱。
     * @param target 要看的位置。
     * @param expected 準星選到的對象是否正確。
     */
    private suspend fun AutotestContext.rightClick(name: String, target: Vec3, expected: (HitResult?) -> Boolean) {
        val player = checkNotNull(client.player)
        val yaw = player.yRot
        val pitch = player.xRot
        client.setScreen(null)
        try {
            val offset = target.subtract(player.eyePosition)
            player.yRot = Math.toDegrees(atan2(-offset.x, offset.z)).toFloat()
            player.xRot = -Math.toDegrees(atan2(offset.y, hypot(offset.x, offset.z))).toFloat()
            if (!check("The crosshair is on $name", waitUntil(CLICK_TICKS) { expected(client.hitResult) }, "${client.hitResult?.location}")) return
            KeyMapping.click(client.options.keyUse.defaultKey)
            waitClientTicks(2)
        } finally {
            player.yRot = yaw
            player.xRot = pitch
        }
    }

    /** 中止對局讓牌桌回到房間。 */
    private suspend fun AutotestContext.endMatch(tableId: Uuid): Boolean = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for the status panel")

    /** 牌桌回到房間並換回原本的設定。 */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        if (!check("The table is a room at the end of the step", endMatch(tableId))) return
        applyRoomSettings(tableId, original, "The room uses its original settings")
    }

    /** 步驟中止對局時的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_table_status"

    /** 輪到本人出牌、不砌牌牆的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/washizu_tiles"

    /** 等待準星、點擊與畫面更新生效的最長 tick 數。 */
    private const val CLICK_TICKS = 40

    /** 點面板時離中央多遠，避開中央的牌。 */
    private const val BESIDE_TILE = 0.14

    /** 點擊後伺服器若要開啟畫面，足夠送達的 tick 數。 */
    private const val SCREEN_TICKS = 10
}

/**
 * 用戶端世界中的桌面局況面板。
 *
 * @param tableId 牌桌識別碼。
 * @return 面板。用戶端還沒收到時為 null。
 */
internal fun AutotestContext.tableStatus(tableId: Uuid): MahjongTableStatusEntity? = client.level
    ?.getEntitiesOfClass(MahjongTableStatusEntity::class.java, AABB(AutotestTable.POSITION).inflate(1.0)) { it.managedTableId == tableId }
    ?.firstOrNull()

/**
 * 從本人的眼睛看向桌面中央，再從同一側靠近中央的上方各拍一張。
 *
 * @param name 截圖名稱。靠近的那張加上 `-close`。
 */
internal suspend fun AutotestContext.shootTableStatus(name: String) {
    val eye = checkNotNull(client.player).getEyePosition(1.0f)
    val center = Vec3.atBottomCenterOf(AutotestTable.POSITION).add(0.0, 1.0, 0.0)
    val away = Vec3(eye.x - center.x, 0.0, eye.z - center.z).normalize()
    shootToward(name, eye, center)
    shootToward("$name-close", center.add(away.scale(CLOSE_DISTANCE)).add(0.0, CLOSE_HEIGHT, 0.0), center)
}

/** 從 [eye] 看向 [target] 截圖。 */
private suspend fun AutotestContext.shootToward(name: String, eye: Vec3, target: Vec3) {
    val dx = target.x - eye.x
    val dz = target.z - eye.z
    val yaw = Math.toDegrees(atan2(-dx, dz)).toFloat()
    val pitch = Math.toDegrees(atan2(eye.y - target.y, hypot(dx, dz))).toFloat()
    screenshotFrom(name, eye, yaw = yaw, pitch = pitch)
}

/** 靠近的鏡頭離桌面中央的水平距離。 */
private const val CLOSE_DISTANCE = 0.3

/** 靠近的鏡頭比桌面高多少格。 */
private const val CLOSE_HEIGHT = 0.75
