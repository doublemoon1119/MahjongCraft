package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraPose
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.PresentationArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.PresentationCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraOrbit
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.figure.FigureFades
import com.doublemoon1119.mahjongcraft.platform.minecraft.figure.FigureOpacity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.TableTileClick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeBackdrop
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.SettlementClick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status.TableStatusPageController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.calledHandTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.entityInteractionReach
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.PagedSettlementPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileSelectionConfirmEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configSaveFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.AccidentalClickGuard
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.DoubleClickDetector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeBackdropFade
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeLeavePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeLeaveReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeMatchStart
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModePlayerCondition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeStage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeStageTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeZoomLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.RaisedTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.SpectatedTablePicker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.TableSightline
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.ChatFormatting
import net.minecraft.client.Camera
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.entity.LivingEntityRenderer
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.lwjgl.glfw.GLFW
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式：鏡頭固定在自己座位的後上方看著牌桌，以游標操作。
 *
 * - 對局進行中，而且摸得到自己的手牌時才能進入，坐著或站著都可以，不必看向牌桌。
 * - 自己沒有對局時旁觀附近的對局：準星對著的牌桌優先，否則是最近的一桌。只能看，可以換到任何一家的方向。
 * - 再按一次按鍵或 Esc 離開。離牌桌太遠、受傷、死亡、被傳送或對局結束時自動離開，見 [MouseModeLeavePolicy]。
 * - 期間開著 [MouseModeScreen]。開啟聊天等其他畫面時鏡頭留在原處，關閉後回到滑鼠模式。
 *
 * @property stateStore 目前同步的牌桌與對局。
 * @property camera 滑鼠模式的鏡頭。
 * @property pointer 游標指著牌桌上的什麼。
 * @property decisions 接收玩家的打牌與選擇。
 * @property statusPages 桌面中央的局況面板。
 * @property handLayout 手牌實際顯示的位置與角度。
 * @property info 畫面邊緣的本局資訊與各家資訊。
 * @property wall 依個人設定藏起來的牌牆。
 * @property popups 打牌與鳴牌的提示。
 * @property dicePopups 擲骰結果的提示。
 * @property configStore 個人設定。
 * @property settingsOpener 開啟完整的客戶端設定。
 * @property positions 各個 HUD 的位置。
 * @property layoutExamples 編輯畫面配置時的範例內容。
 * @property handSort 自動整理手牌的設定。拖曳手牌改變順序後關閉。
 * @property tileAssetRegistry 牌面素材的登記，用來找出吃、碰、槓會用到的手牌。
 * @property clock 判斷誤點、連點與選中的牌升起多少的時鐘。
 */
class MouseModeController(
    private val stateStore: ClientMahjongStateStore,
    private val camera: MouseModeCamera,
    private val pointer: MouseModePointer,
    private val decisions: PlayerDecisionHudController,
    private val statusPages: TableStatusPageController,
    private val handLayout: ClientHandTileLayoutController,
    private val info: MouseModeInfoRenderer,
    private val wall: MouseModeWall,
    private val popups: MouseModePopupRenderer,
    private val dicePopups: MouseModeDicePopupRenderer,
    private val configStore: MahjongClientConfigStore,
    private val settingsOpener: MouseModeSettingsOpener,
    private val positions: MouseModeHudPositions,
    private val layoutExamples: MouseModeLayoutExamples,
    private val handSort: ClientAutoSortHandPreferenceService,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val clock: RealTimeClientMonotonicClock,
) {
    /**
     * 進行中的滑鼠模式。
     *
     * @property seat 所在的牌桌與座位。
     * @property condition 上一個 tick 的玩家狀況。
     * @property spectating 是否在旁觀別人的對局。
     * @param settlementClicks 進入前點過結算面板幾次。接著往上數，重新進入時不會被當成又點了一次。
     */
    private class Session(var seat: MouseModeSeat, var condition: MouseModePlayerCondition, val spectating: Boolean, settlementClicks: Int) {
        /** 鏡頭該看牌桌、演出還是結算面板。 */
        val stages = MouseModeStageTracker()

        /** 旁觀時自己轉動的鏡頭。正對著 [seat] 時為 null。 */
        var orbit: TableCameraOrbit? = null

        /** 結算面板出現過，後面的牌桌要維持調暗，直到接下來沒有結算面板為止。 */
        var dimmed = false

        /** 對局結束、也沒有演出後過了幾個 tick。 */
        var finishedTicks = 0

        /** 最近一次點擊結算面板。 */
        var settlementClick = SettlementClick(count = settlementClicks, playing = !spectating, direction = null)
    }

    /**
     * 決定最多能放大到多少的條件。
     *
     * @property aspect 畫面寬度除以高度。
     * @property pitchDegrees 鏡頭往下看的角度。
     * @property tiltDegrees 手牌往後傾斜的角度。
     * @property hand 手牌佔的大小。
     */
    private data class ZoomLimitSource(val aspect: Double, val pitchDegrees: Int, val tiltDegrees: Int, val hand: ClientHandTileLayoutController.HandSize)

    /** 提供給畫面繪製的鏡頭與游標。 */
    private inner class View : MouseModeView {
        override val isAway: Boolean get() = camera.isAway

        override fun nextFrame(camera: Camera): CameraPose? = this@MouseModeController.camera.nextFrame(camera).also { advanceBackdrop() }

        override val settlementBackdrop: MouseModeBackdrop? get() = currentBackdrop()

        override fun fov(player: Double): Double = camera.fov(player)

        override fun pick(client: Minecraft): HitResult? = session?.let {
            // 結算面板擋在牌桌前面，游標不會指到面板後面的牌。
            if (it.stages.stage == MouseModeStage.SETTLEMENT) pointer.nothing(client) else pointer.pick(client)
        }

        override fun cursorDirection(client: Minecraft): Vec3? = if (isActive) pointer.direction(client) else null

        override fun cameraView(tableId: Uuid): MouseModeCameraView? = camera.current?.takeIf { viewedSeat?.tableId == tableId }?.let {
            MouseModeCameraView(shot = it, aspect = aspectOf(Minecraft.getInstance()), progress = camera.progress)
        }

        override fun settlementClick(tableId: Uuid): SettlementClick? = session?.takeIf { it.seat.tableId == tableId }?.settlementClick

        override fun showTooltip(text: Component) {
            if (isActive) tooltip = text
        }

        override fun hides(entity: Entity): Boolean = when {
            !camera.isAway -> false

            entity === Minecraft.getInstance().player -> true

            // 選好牌之後按畫面上的按鈕確認。
            entity is MahjongTileSelectionConfirmEntity -> true

            entity is MahjongTileEntity -> camera.progress >= HIDING_PROGRESS && wall.hides(entity)

            else -> opacity(entity) <= 0f
        }

        override fun opacity(entity: Entity): Float {
            if (!camera.isAway) figureFades.clear()
            if (!camera.isAway || entity !is LivingEntity && entity !is MahjongBotEntity || entity.isInvisible) return 1f
            val target = figureOpacity(entity)
            return if (fades(entity)) {
                figureFades.opacityOf(entity.id, target, clock.now())
            } else if (target < 1f) {
                0f
            } else {
                1f
            }
        }
    }

    /**
     * 一個人應有的不透明度。
     *
     * - 移動到一半才開始變淡，離開玩家的視角之前看得到的人不會消失。
     * - 正對著一家時，坐在鏡頭這一側的人不畫，才不會與放大的手牌重疊。
     * - 自己轉動鏡頭時，真的擋住牌桌的人畫成半透明。
     *
     * @param entity 人。
     * @return 0 到 1 之間的不透明度，0 表示不畫。
     */
    private fun figureOpacity(entity: Entity): Float {
        val seat = viewedSeat?.takeIf { camera.progress >= HIDING_PROGRESS } ?: return 1f
        if (!turned) return if (seat.blocksView(entity.x, entity.z)) 0f else 1f
        val eye = camera.current?.pose ?: return 1f
        val box = entity.boundingBox
        val blocks = TableSightline(centerX = seat.centerX, tabletopY = seat.tabletopY, centerZ = seat.centerZ).isBlockedBy(
            eye = DiceAnimationVector(eye.x, eye.y, eye.z),
            body = TableSightline.Body(x = entity.x, z = entity.z, halfWidth = box.xsize / 2, bottomY = box.minY, topY = box.maxY),
        )
        return if (blocks) FigureOpacity.TRANSLUCENT else 1f
    }

    /**
     * 是否能畫成半透明：機器人與原版的生物。其他模組的模型不一定支援，改為直接不畫。
     *
     * @param entity 人。
     * @return 能畫成半透明時為 true。
     */
    private fun fades(entity: Entity): Boolean = entity is MahjongBotEntity ||
        BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).namespace == ResourceLocation.DEFAULT_NAMESPACE &&
        Minecraft.getInstance().entityRenderDispatcher.getRenderer(entity) is LivingEntityRenderer<*, *>

    /** 這一幀世界中的面板要在游標旁顯示的文字。沒有時為 null。 */
    private var tooltip: Component? = null

    /** 開關滑鼠模式的按鍵，預設單引號。 */
    lateinit var toggleKey: KeyMapping
        private set

    /** 進行中的滑鼠模式。不在模式中時為 null。 */
    private var session: Session? = null

    /** 鏡頭最近看著的牌桌與座位。離開後鏡頭移回去的期間仍是同一個。 */
    private var viewedSeat: MouseModeSeat? = null

    /** 鏡頭是否正停在自己轉動到的角度，而不是正對著一家。 */
    private var turned = false

    /** 擋住牌桌的人的淡入淡出。 */
    private val figureFades = FigureFades()

    /** 按鍵按下後還沒放開。按住不放時系統會重複送出按鍵，這段期間不再切換。 */
    private var holdingKey = false

    /** 目前的放大倍率。進入時取自個人設定，滾輪停下後存回去。 */
    private var zoom = TableCameraView.DEFAULT_ZOOM

    /** [zoom] 上一次取自或存回個人設定時的百分比。不同時表示在別的畫面改過。 */
    private var savedZoomPercent = 0

    /** 滾輪停下後還要幾個 tick 才保存遠近，0 表示沒有等待保存的調整。 */
    private var zoomSaveTicks = 0

    /** 本人的對局是不是剛開始，決定何時自動進入或提示按鍵。 */
    private val matchStart = MouseModeMatchStart()

    /** 點兩下打出時，第一下選中的牌。 */
    private val raisedTiles = RaisedTiles()

    /** 游標指著吃、碰、槓的按鈕時，會用到而浮起的手牌。 */
    private val calledTiles = RaisedTiles()

    /** 選中牌時所屬的決策。換了決策就放下。 */
    private var raisedDecision: String? = null

    /** 判斷是否在空白處連點兩下。 */
    private val blankClicks = DoubleClickDetector()

    /** 點過結算面板幾次，離開滑鼠模式後也不歸零。 */
    private var settlementClicks = 0

    /** 桌上的手牌離座位正中間多遠，往右手邊為正。移到鏡頭前面時以它置中。 */
    private var handShift = 0.0

    /** 旁觀時移到鏡頭前面的手牌屬於哪張牌桌的誰，包含正在移回桌上的時候。沒有時為 null。 */
    private var watchedHand: Pair<Uuid, Uuid>? = null

    /** 滑鼠模式中的簡短提示。 */
    internal val notice = MouseModeNotice(clock)

    /** 旁觀時要攤開平放的手牌。沒有時為 null。 */
    private var laidHands: ClientHandTileLayoutController.TableHands? = null

    /** 要把透明牌的牌面投影到桌面上的手牌。沒有時為 null。 */
    private var projectedHands: ClientHandTileLayoutController.ProjectedHands? = null

    /** 滑鼠模式的個人設定。 */
    private val config: MouseModeConfig get() = configStore.current.mouseMode

    /** 目前的設定，遠近為畫面上看到的，包含還沒存回去的滾輪調整。 */
    internal val settings: MouseModeConfig get() = config.copy(zoomPercent = zoomPercent)

    /** 目前看到的遠近換算成的百分比。 */
    private val zoomPercent: Int get() = min(wantedZoomPercent, maximumZoomPercent)

    /** 玩家想要的遠近換算成的百分比，存回個人設定時使用。 */
    private val wantedZoomPercent: Int get() = (zoom * PERCENT).roundToInt().coerceIn(MouseModeConfig.ZOOM_PERCENT_RANGE)

    /** 最多能放大到的倍率，以及計算時的條件。條件不變時沿用。 */
    private var zoomLimit: Pair<ZoomLimitSource, Double>? = null

    /** 目前的手牌佔的大小。還沒有手牌時以十四張計算。 */
    private var handSize = ClientHandTileLayoutController.HandSize.of(standing = USUAL_STANDING_TILES, melds = 0, size = MahjongTileSize.BASE)

    /** 目前的畫面與手牌最多能放大到的倍率。 */
    private val maximumZoom: Double
        get() {
            val source = ZoomLimitSource(aspect = aspectOf(Minecraft.getInstance()), pitchDegrees = config.pitchDegrees, tiltDegrees = config.handTilt.degrees, hand = handSize)
            zoomLimit?.let { (used, limit) -> if (used == source) return limit }
            return MouseModeZoomLimit.of(
                aspect = source.aspect,
                pitchDegrees = source.pitchDegrees.toDouble(),
                tiltDegrees = source.tiltDegrees.toDouble(),
                handWidth = source.hand.width,
                tileSize = source.hand.tileSize,
            ).also { zoomLimit = source to it }
        }

    /** 目前的畫面與手牌最多能放大到的百分比。 */
    internal val maximumZoomPercent: Int get() = floor(maximumZoom * PERCENT + PERCENT_TOLERANCE).toInt()

    /** 滾輪還沒轉滿一度的角度調整。 */
    private var pendingPitch = 0.0

    /** 結算期間調暗牌桌的程度。 */
    private val backdrop = MouseModeBackdropFade()

    /** 上一幀更新 [backdrop] 的時間。鏡頭在玩家的視角時為 null。 */
    private var backdropUpdatedAt: Duration? = null

    /** 開啟客戶端設定的按鍵。 */
    internal val settingsKey: KeyMapping get() = settingsOpener.openKey

    /** 忽略剛輪到自己或剛切回視窗時的誤點。 */
    private val clickGuard = AccidentalClickGuard()

    /** 是否在滑鼠模式中。 */
    val isActive: Boolean get() = session != null

    /** 是否正在以滑鼠模式旁觀。 */
    val isSpectating: Boolean get() = session?.spectating == true

    /**
     * 登記按鍵與事件。
     *
     * @param events 用戶端事件。
     */
    fun register(events: ClientEvents) {
        toggleKey = events.registerKeyMapping(
            mapping = KeyMapping(
                MinecraftMouseModeKeys.TOGGLE_KEY,
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_APOSTROPHE,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        MouseModeHook.activate(View())
        events.hidePlayerHudWhile { camera.isAway }
        info.register()
        events.onHudRenderBeforeChat(popups::render)
        events.onHudRenderBeforeChat(dicePopups::render)
        events.onHudRenderBeforeChat(info::render)
        decisions.onScreenInput = { matches ->
            matches(toggleKey).also { if (it) toggle(Minecraft.getInstance()) }
        }
        handLayout.ownHandTilt = { (camera.handProgress * config.handTilt.degrees).toFloat() }
        handLayout.ownHandOffset = camera::handOffset
        handLayout.watchedHand = { watchedHand }
        handLayout.laidHands = { laidHands }
        handLayout.projectedHands = { projectedHands }
        handLayout.ownRaisedTiles = ::raisedHeights
        events.onClientTickEnd(::tick)
        events.onClientDisconnect {
            endSession()
            matchStart.reset()
            camera.cut()
        }
    }

    /**
     * 按下按鍵時進入或離開。
     *
     * @param client 用戶端。
     */
    fun toggle(client: Minecraft) {
        if (holdingKey) return
        holdingKey = true
        if (session == null) {
            enter(client).messageKey?.let { client.player?.displayClientMessage(Component.translatable(it), true) }
        } else {
            leave()
            if (client.screen is MouseModeScreen) client.setScreen(null)
        }
    }

    /** 玩家自己離開。 */
    fun leave() = leave(MouseModeLeaveReason.PLAYER)

    /**
     * 旁觀時換到另一家的方向看，自己轉動過的鏡頭回到正對著這一家。不在旁觀時沒有作用。
     *
     * @param seatIndex 座位索引。
     */
    fun lookFrom(seatIndex: Int) {
        val current = session?.takeIf { it.spectating } ?: return
        current.seat = findSeat(Minecraft.getInstance(), current.seat.tableId, seatIndex) ?: return
        current.orbit = null
    }

    /** 現在是否可以轉動鏡頭。只有旁觀時，而且鏡頭看著牌桌、沒有演出或結算時可以。 */
    internal val canOrbit: Boolean get() = session?.let { it.spectating && it.stages.stage == MouseModeStage.TABLE } == true

    /**
     * 旁觀時拖曳轉動鏡頭。手牌先回到桌上，畫面邊緣的資訊依最接近正對著的一家排列。
     *
     * @param right 往右拖曳的 GUI 像素。
     * @param down 往下拖曳的 GUI 像素。
     */
    internal fun orbitBy(right: Double, down: Double) {
        val current = session?.takeIf { canOrbit } ?: return
        val started = current.orbit ?: TableCameraOrbit(yawDegrees = current.seat.yaw, pitchDegrees = config.pitchDegrees.toDouble())
        val orbit = started.dragged(right, down)
        current.orbit = orbit
        val client = Minecraft.getInstance()
        val yaws = findTable(client, current.seat.tableId)?.let { seatYaws(current.seat.tableId, it) } ?: return
        orbit.nearestSeat(yaws)?.let { findSeat(client, current.seat.tableId, it) }?.let { current.seat = it }
        val player = client.player ?: return
        aimCamera(client, player, current, current.stages.stage)
    }

    /**
     * 旁觀時換到相鄰一家的方向看。不在旁觀時沒有作用。
     *
     * @param clockwise 是否換到畫面左邊的那一家，否則為右邊。
     */
    fun lookFromNextSeat(clockwise: Boolean) {
        val current = session?.takeIf { it.spectating } ?: return
        val count = stateStore.gameSnapshot(current.seat.tableId)?.players?.size ?: return
        lookFrom((current.seat.seatIndex + if (clockwise) -1 else 1).mod(count))
    }

    /**
     * 以滾輪放大或縮小，停下 [ZOOM_SAVE_TICKS] 後保存。
     *
     * @param amount 捲動量，往上為正、放大。
     */
    fun zoomBy(amount: Double) {
        val maximum = maximumZoom
        val shown = min(zoom, maximum)
        // 已經放到最大時維持玩家想要的倍率，換成較窄的手牌時才會跟著放大。
        if (amount > 0 && shown >= maximum) return
        zoom = (shown * ZOOM_STEP.pow(amount)).coerceIn(TableCameraView.ZOOM_RANGE.start, maximum)
        zoomSaveTicks = ZOOM_SAVE_TICKS
    }

    /**
     * 按著 Ctrl 以滾輪改變往下看的角度，轉一格一度，馬上保存。自己轉動鏡頭時只改變現在的角度，不保存。
     *
     * @param amount 捲動量，往上為正、從更高的地方往下看。
     */
    fun tiltBy(amount: Double) {
        session?.let { current ->
            current.orbit?.let {
                current.orbit = it.tilted(amount)
                return
            }
        }
        pendingPitch += amount
        val degrees = pendingPitch.toInt()
        if (degrees == 0) return
        pendingPitch -= degrees
        saveConfig { it.copy(pitchDegrees = (it.pitchDegrees + degrees).coerceIn(MouseModeConfig.PITCH_DEGREES_RANGE)) }
    }

    /**
     * 在設定面板改了選項，馬上生效並保存。
     *
     * @param updated 改好的設定。
     */
    internal fun changeSettings(updated: MouseModeConfig) {
        if (updated.zoomPercent != zoomPercent) zoom = zoomOf(updated)
        saveConfig { updated.copy(zoomPercent = wantedZoomPercent) }
        savedZoomPercent = config.zoomPercent
    }

    /** 在別的畫面改過遠近時改用新的，離開時才不會用舊的蓋掉。 */
    private fun followSavedZoom() {
        if (config.zoomPercent == savedZoomPercent) return
        savedZoomPercent = config.zoomPercent
        zoom = zoomOf(config)
    }

    /**
     * 保存滾輪調整的遠近，沒有等待保存的調整時不寫檔。
     *
     * 開啟聊天或設定畫面前先保存，在那裡看到與修改的才是目前的遠近。
     */
    internal fun keepZoom() {
        if (zoomSaveTicks == 0) return
        zoomSaveTicks = 0
        followSavedZoom()
        saveConfig { it.copy(zoomPercent = wantedZoomPercent) }
        savedZoomPercent = config.zoomPercent
    }

    /** 設定中的遠近換算成放大倍率。 */
    private fun zoomOf(config: MouseModeConfig): Double = (config.zoomPercent / PERCENT).coerceIn(TableCameraView.ZOOM_RANGE)

    /**
     * 開啟完整的客戶端設定，關閉後回到滑鼠模式。
     *
     * @param screen 滑鼠模式的畫面。
     */
    internal fun openAllSettings(screen: Screen) {
        // 設定畫面建立時就讀取設定，不能等到這個畫面移除才保存。
        keepZoom()
        settingsOpener.openFrom(screen)
    }

    /** 前進到這一幀，結算期間把牌桌調暗。接下來沒有結算面板時才恢復。 */
    private fun advanceBackdrop() {
        val now = clock.now()
        val elapsed = backdropUpdatedAt?.let { now - it } ?: Duration.ZERO
        backdropUpdatedAt = now.takeIf { camera.isAway }
        if (camera.isAway) backdrop.advance(session?.dimmed == true, elapsed) else backdrop.reset()
    }

    /** 這一幀結算面板後面的暗幕。不必調暗，或以 F1 隱藏畫面時為 null。 */
    private fun currentBackdrop(): MouseModeBackdrop? {
        val seat = viewedSeat ?: return null
        val shot = camera.current ?: return null
        val client = Minecraft.getInstance()
        val opacity = backdrop.opacity * camera.progress
        if (opacity <= 0 || client.options.hideGui) return null
        val distance = Vec3(shot.pose.x, shot.pose.y, shot.pose.z).distanceTo(Vec3(seat.centerX, seat.tabletopY, seat.centerZ))
        return MouseModeBackdrop(
            view = MouseModeCameraView(shot = shot, aspect = aspectOf(client), progress = camera.progress),
            opacity = opacity.toFloat(),
            distance = distance,
        )
    }

    /** 滑鼠模式的畫面剛顯示。關閉前一個畫面時多點的一下不會點到牌。 */
    internal fun screenShown() = clickGuard.restart(clock.now())

    /**
     * 現在的點擊是否算數。剛進入、剛輪到自己或剛切回視窗時不算。
     *
     * @param client 用戶端。
     * @return 算數時為 true。
     */
    fun acceptsClicks(client: Minecraft): Boolean {
        updateClickGuard(client)
        return clickGuard.accepts(clock.now())
    }

    /**
     * 讓誤點的判斷跟上目前的決策與視窗。點擊可能比 tick 更早看到新的狀況，所以每次點擊前也要更新。
     *
     * @param client 用戶端。
     */
    private fun updateClickGuard(client: Minecraft) = clickGuard.update(decisions.decisionKey, windowActive = client.isWindowActive, now = clock.now())

    /**
     * 游標現在指著牌桌上的什麼。
     *
     * @param entity 游標指著的實體。
     * @return 指著的東西。不在滑鼠模式中時為 null。
     */
    private fun pressAt(entity: Entity?): MouseModePress? = session?.let {
        val settlement = it.stages.stage == MouseModeStage.SETTLEMENT
        MouseModePress(
            settlement = settlement,
            tileEntityId = entity?.uuid?.toKotlinUuid().takeUnless { settlement },
            decisionKey = decisions.decisionKey,
        )
    }

    /** 游標指著的牌。沒有時為 null。 */
    private fun pointedEntity(client: Minecraft): Entity? = (pointer.pick(client) as? EntityHitResult)?.entity

    /**
     * 在牌桌上按下左鍵。桌面中央的面板馬上切換，其他的等放開時才處理，見 [releaseTable]。
     *
     * @param client 用戶端。
     * @return 按住的東西。放開時不必處理時為 null。
     */
    internal fun pressTable(client: Minecraft): MouseModePress? {
        val current = session ?: return null
        val entity = pointedEntity(client)
        val press = pressAt(entity) ?: return null
        // 結算面板隱藏時看不到內容，點擊不換頁。
        if (press.settlement) return press.takeUnless { client.options.hideGui }
        val level = client.level ?: return null
        val tabletop = if (entity == null) pointer.tabletopPoint(client, current.seat.tabletopY) else null
        val controllerPos = BlockPos.containing(current.seat.centerX, current.seat.tabletopY - HALF_BLOCK, current.seat.centerZ)
        if (statusPages.click(level, entity, tabletop, controllerPos)) {
            blankClicks.reset()
            return null
        }
        // 旁觀時只能看。
        return press.takeUnless { current.spectating }
    }

    /**
     * 剛輪到自己、點擊還不算數時按下左鍵。這時只能拖曳自己的立牌，或在空白處按住看分差。
     *
     * @param client 用戶端。
     * @return 按住的東西。按著別的東西或旁觀時為 null。
     */
    internal fun pressBeforeClicks(client: Minecraft): MouseModePress? {
        if (isSpectating) return null
        val entity = pointedEntity(client)
        return if (entity == null) pressAt(null)?.takeIf { it.isBlank } else entity.takeIf { arrangeableTile(it) != null }?.let(::pressAt)
    }

    /**
     * 一張牌是不是現在可以拖曳的立牌。剛摸到的牌不能拖曳。
     *
     * @param entity 牌。
     * @return 牌的識別碼。不能拖曳時為 null。
     */
    private fun arrangeableTile(entity: Entity): Uuid? {
        val current = session?.takeIf { !it.spectating && it.stages.stage == MouseModeStage.TABLE } ?: return null
        val tile = (entity as? MahjongTileEntity)?.takeIf { it.managedTableId == current.seat.tableId } ?: return null
        return stateStore.snapshotTileId(tile)?.takeIf { it in handLayout.rearrangement.arranged }
    }

    /**
     * 按住的是不是自己可以拖曳的立牌。手牌正在讓位、暫時還不能拿起時也算。
     *
     * @param client 用戶端。
     * @param press 按住的東西。
     * @return 是時為 true。
     */
    internal fun canArrange(client: Minecraft, press: MouseModePress): Boolean = arrangeableTile(client, press) != null

    /** 按住的立牌的識別碼。不能拖曳時為 null。 */
    private fun arrangeableTile(client: Minecraft, press: MouseModePress): Uuid? = client.level?.entitiesForRendering()?.firstOrNull { it.uuid.toKotlinUuid() == press.tileEntityId }?.let(::arrangeableTile)

    /**
     * 開始拖曳按住的手牌。
     *
     * @param client 用戶端。
     * @param press 按住的東西。
     * @param mouseX 按下時滑鼠的水平位置。
     * @return 開始拖曳時為 true。按住的不是可以拖曳的立牌時為 false。
     */
    internal fun startArranging(client: Minecraft, press: MouseModePress, mouseX: Double): Boolean {
        val tileId = arrangeableTile(client, press) ?: return false
        val column = handColumnAt(client, mouseX) ?: return false
        if (!handLayout.rearrangement.grab(tileId, column)) return false
        raisedTiles.select(emptySet(), clock.now())
        blankClicks.reset()
        return true
    }

    /**
     * 把拖曳中的手牌移到游標的位置。
     *
     * @param client 用戶端。
     * @param mouseX 滑鼠的水平位置。
     */
    internal fun arrangeTo(client: Minecraft, mouseX: Double) {
        handColumnAt(client, mouseX)?.let(handLayout.rearrangement::dragTo)
    }

    /**
     * 放開拖曳中的手牌。順序改變時關閉自動整理手牌，否則下一次理牌會把順序改回去。
     */
    internal fun finishArranging() {
        if (!handLayout.rearrangement.release() || !handSort.current()) return
        val message = when (val result = handSort.set(false)) {
            is ClientAutoSortHandPreferenceUpdateResult.Updated, is ClientAutoSortHandPreferenceUpdateResult.Unchanged -> Component.translatable(MinecraftMouseModeKeys.HAND_SORT_OFF)

            is ClientAutoSortHandPreferenceUpdateResult.SaveFailed -> configSaveFailureMessage(
                settingName = Component.translatable(MinecraftClientConfigScreenKeys.AUTO_SORT_HAND),
                details = result.failure.message,
            )

            is ClientAutoSortHandPreferenceUpdateResult.SyncFailed -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_PREFERENCE_SYNC_FAILED)
        }
        notice.show(message)
    }

    /** 取消拖曳，手牌恢復拖曳前的順序。沒有在拖曳時沒有作用。 */
    internal fun cancelArranging() = handLayout.rearrangement.cancel()

    /**
     * 滑鼠的水平位置對應到手牌的第幾格。
     *
     * @param client 用戶端。
     * @param mouseX 滑鼠的水平位置。
     * @return 第幾格，最左邊的立牌為 0。沒有手牌時為 null。
     */
    private fun handColumnAt(client: Minecraft, mouseX: Double): Double? {
        val shot = camera.current ?: return null
        return handLayout.ownRow?.columnAt(shot = shot, right = mouseX / client.window.guiScaledWidth * 2 - 1, aspect = aspectOf(client))
    }

    /**
     * 在牌桌上按下右鍵，放開時才處理，見 [releaseSecondary]。
     *
     * @param client 用戶端。
     * @return 按住的東西。不在滑鼠模式中時為 null。
     */
    internal fun pressSecondary(client: Minecraft): MouseModePress? = pressAt(pointedEntity(client))

    /**
     * 在牌桌上放開左鍵：打出或選取按住的牌，或表示看完結算的這一頁。游標移到別處、或已經換了決策時不算。
     *
     * @param client 用戶端。
     * @param press 按下時指著的東西。
     */
    internal fun releaseTable(client: Minecraft, press: MouseModePress) {
        val current = session ?: return
        val entity = pointedEntity(client)
        if (pressAt(entity) != press) return
        if (press.settlement) {
            settlementClicks++
            current.settlementClick = current.settlementClick.copy(count = settlementClicks, direction = pointer.direction(client))
            return
        }
        if (entity != null) {
            blankClicks.reset()
            if (entity is MahjongTileEntity) clickTile(client, entity)
            return
        }
        val now = clock.now()
        raisedTiles.select(emptySet(), now)
        if (blankClicks.click(now)) quickSelect(MouseModeQuickInput.DOUBLE_CLICK_BLANK)
    }

    /**
     * 在牌桌上放開右鍵。個人設定指定以右鍵快速跳過或打牌時才有作用。
     *
     * @param client 用戶端。
     * @param press 按下時指著的東西。
     */
    internal fun releaseSecondary(client: Minecraft, press: MouseModePress) {
        if (pressAt(pointedEntity(client)) == press) quickSelect(MouseModeQuickInput.RIGHT_CLICK)
    }

    /** 升起的手牌這一刻的高度：點兩下打出時選中的牌，以及吃、碰、槓會用到的牌。 */
    private fun raisedHeights(): Map<Uuid, Float> {
        val now = clock.now()
        calledTiles.select(pointedCallTiles(Minecraft.getInstance()), now)
        val called = calledTiles.heights(now)
        return raisedTiles.heights(now).toMutableMap().apply { called.forEach { (id, height) -> merge(id, height, ::maxOf) } }
    }

    /**
     * 游標指著吃、碰、槓的按鈕時，會用到自己手上的哪些牌。
     *
     * @param client 用戶端。
     * @return 會用到的手牌。沒有指著這些按鈕時為空集合。
     */
    private fun pointedCallTiles(client: Minecraft): Set<Uuid> {
        val current = session ?: return emptySet()
        val action = (client.screen as? MouseModeScreen)?.pointedAction ?: return emptySet()
        val playerId = client.player?.uuid?.toKotlinUuid() ?: return emptySet()
        val hand = stateStore.gameSnapshot(current.seat.tableId)?.players?.firstOrNull { it.id == playerId }?.hand ?: return emptySet()
        val faces = (hand.standingTiles + listOfNotNull(hand.lastDrawn)).distinctBy { it.id }.mapNotNull { tile ->
            tile.face?.let { tile.id to it.toAssetKey(tileAssetRegistry) }
        }
        return calledHandTiles(action, faces)
    }

    /**
     * 是否正按住空白處，讓各家的資訊顯示與自己的分差。
     *
     * @param client 用戶端。
     * @return 正在顯示分差時為 true。
     */
    fun comparesScores(client: Minecraft): Boolean = (client.screen as? MouseModeScreen)?.comparesScores == true

    /**
     * 點擊一張牌。設定為點兩下打出時，第一下只選中會打出的牌。
     *
     * @param client 用戶端。
     * @param tile 被點的牌。
     */
    private fun clickTile(client: Minecraft, tile: MahjongTileEntity) {
        val now = clock.now()
        val tileId = stateStore.snapshotTileId(tile)
        if (config.discardStyle == MouseModeDiscardStyle.DOUBLE_CLICK && tileId !in raisedTiles.tileIds && decisions.submitsOnClick(tile)) {
            raisedTiles.select(setOfNotNull(tileId), now)
            return
        }
        raisedTiles.select(emptySet(), now)
        when (decisions.clickTile(tile)) {
            TableTileClick.IGNORED -> Unit
            // 打出後等伺服器回應，這段時間連點不會再送出一次。
            TableTileClick.HANDLED -> clickGuard.restart(now)
            TableTileClick.WIN_FIRST -> notice.show(Component.translatable(MinecraftMouseModeKeys.WIN_FIRST))
        }
    }

    /**
     * 鏡頭與手牌停好時，自己的手牌在畫面的哪裡。按鈕與倒數放在它上方。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @return 手牌的範圍。沒有把手牌移到鏡頭前面時為 null。
     */
    internal fun handArea(width: Int, height: Int): MouseModeHandArea? = camera.handTarget?.let { MouseModeHandArea.of(it, width, height) }

    /** 點了畫面上的按鈕或資訊，之前在空白處的點擊不再算進連點。 */
    fun interruptBlankClicks() = blankClicks.reset()

    /**
     * 依個人設定以快速操作跳過，或打出剛摸到的牌。
     *
     * @param input 玩家做的操作。
     */
    private fun quickSelect(input: MouseModeQuickInput) {
        if (session?.spectating != false) return
        val sent = decisions.quickSelect(passes = config.quickPass == input, discardsDrawn = config.quickDiscardDrawn == input)
        if (!sent) return
        raisedTiles.select(emptySet(), clock.now())
        clickGuard.restart(clock.now())
    }

    /**
     * 操作面板上一個動作的按鈕中心，供自動測試把游標放在按鈕上。
     *
     * @param client 用戶端。
     * @param token 動作的權威 token。
     * @return 按鈕中心的 GUI 座標。沒有顯示這個動作時為 null。
     */
    fun buttonCenter(client: Minecraft, token: String): Pair<Int, Int>? = (client.screen as? MouseModeScreen)?.buttonCenter(token)

    /**
     * 設定按鈕、設定面板或編輯畫面配置時的一顆按鈕的中心，供自動測試把游標放在按鈕上。
     *
     * @param client 用戶端。
     * @param label 按鈕上的文字。
     * @param occurrence 相同文字的按鈕中由上而下的第幾顆，從 0 開始。
     * @return 按鈕中心的 GUI 座標。沒有顯示這顆按鈕時為 null。
     */
    fun settingsButtonCenter(client: Minecraft, label: String, occurrence: Int = 0): Pair<Int, Int>? = (client.screen as? MouseModeScreen)?.settingsButtonCenter(label, occurrence)

    /**
     * 編輯畫面配置時一個 HUD 的範圍，供自動測試拖動。
     *
     * @param client 用戶端。
     * @param element HUD。
     * @return 範圍。沒有在編輯時為 null。
     */
    fun editedArea(client: Minecraft, element: MouseModeHudElement): ScreenRectangle? = (client.screen as? MouseModeScreen)?.editedArea(element)

    /**
     * 取出這一幀要在游標旁顯示的文字，下一幀要重新指定。
     *
     * @return 文字。沒有時為 null。
     */
    fun takeTooltip(): Component? = tooltip.also { tooltip = null }

    /**
     * 處理按鍵，檢查是否要離開，並更新鏡頭要停的位置。
     *
     * @param client 用戶端。
     */
    private fun tick(client: Minecraft) {
        if (holdingKey && !isKeyHeld(client)) holdingKey = false
        while (toggleKey.consumeClick()) {
            if (client.screen == null) toggle(client)
        }
        updateMatchStart(client)
        // 重新開啟自動整理手牌後，恢復伺服器排好的順序。
        if (handSort.current() && handLayout.rearrangement.isArranged && !handLayout.rearrangement.isDragging) handLayout.rearrangement.clear()
        val current = session
        if (current == null) {
            if (camera.handProgress <= 0.0) watchedHand = null
            greet(client)
            return
        }
        followSavedZoom()
        if (zoomSaveTicks == 1) {
            keepZoom()
        } else if (zoomSaveTicks > 1) {
            zoomSaveTicks--
        }
        val player = client.player
        if (player == null) {
            endSession()
            camera.cut()
            return
        }
        if (current.spectating && runningTable(player) != null) {
            // 自己的對局開始了，不再旁觀。
            leave()
            if (client.screen is MouseModeScreen) client.setScreen(null)
            return
        }
        val seat = if (current.spectating) findSeat(client, current.seat.tableId, current.seat.seatIndex) else findSeat(client, player)
        if (seat != null) current.seat = seat
        // 滑鼠模式中換成新的一場時已經在裡面，之後離開不再自動進入。
        if (!current.spectating) matchStart.handled()
        info.show(current.seat)
        wall.update(client, current.seat.tableId)
        val condition = conditionOf(client, player, current.seat, current.spectating, extraReach = LEAVING_REACH)
        val stage = updateStage(client, current)
        // 終局結算在對局結束之後才播放，播完才離開。
        val playing = if (current.spectating) stateStore.allowsSpectating(current.seat.tableId) else runningTable(player) == current.seat.tableId
        // 對局結束後要看終局結算，不再編輯畫面配置。
        if (!playing) (client.screen as? MouseModeScreen)?.finishEditing()
        val matchRunning = playing || stage != MouseModeStage.TABLE
        current.finishedTicks = if (matchRunning) 0 else current.finishedTicks + 1
        val reason = MouseModeLeavePolicy.reasonToLeave(
            previous = current.condition,
            current = condition,
            matchRunning = current.finishedTicks <= FINISHED_GRACE_TICKS,
        )
        current.condition = condition
        if (reason != null) {
            leave(reason)
            reason.messageKey?.let { player.displayClientMessage(Component.translatable(it), true) }
            if (client.screen is MouseModeScreen) client.setScreen(null)
            return
        }
        aimCamera(client, player, current, stage)
        if (decisions.decisionKey != raisedDecision) {
            raisedDecision = decisions.decisionKey
            raisedTiles.select(emptySet(), clock.now())
            blankClicks.reset()
        }
        updateClickGuard(client)
        // 聊天期間出現的新決策可能先開了獨立的操作畫面，在滑鼠模式中一律改用同一個畫面。
        if (client.screen == null || client.screen is PlayerDecisionScreen) showScreen(client)
    }

    /**
     * 進入滑鼠模式。不在滑鼠模式中才能呼叫。
     *
     * 從聊天欄執行指令時，聊天畫面隨後會關閉目前的畫面，由下一個 tick 重新開啟滑鼠模式的畫面。
     *
     * @param client 用戶端。
     * @return 是否已經進入，或不能進入的原因。
     */
    internal fun enter(client: Minecraft): MouseModeEntry {
        val player = client.player ?: return MouseModeEntry.PLAYER_UNAVAILABLE
        val spectating = runningTable(player) == null
        val seat = if (spectating) findSpectatedSeat(client, player) else findSeat(client, player)
        val condition = seat?.let { conditionOf(client, player, it, spectating, extraReach = 0.0) }
        return when {
            condition != null && !condition.alive -> MouseModeEntry.PLAYER_UNAVAILABLE

            condition?.inReach == true -> {
                session = Session(seat, condition, spectating, settlementClicks)
                zoom = zoomOf(config)
                savedZoomPercent = config.zoomPercent
                if (spectating) {
                    notice.show(Component.translatable(MinecraftMouseModeKeys.SPECTATE_HINT))
                } else {
                    watchedHand = null
                    matchStart.handled()
                    // 已經知道打牌時怎麼進入，之後不再提示按鍵。
                    saveConfig { it.copy(keyHintEnabled = false) }
                }
                // 進入前的按鍵提示不再需要。
                if (!spectating) client.gui.setOverlayMessage(Component.empty(), false)
                info.show(seat)
                wall.update(client, seat.tableId)
                val started = checkNotNull(session)
                aimCamera(client, player, started, updateStage(client, started))
                decisions.restorePanel()
                showScreen(client)
                MouseModeEntry.ENTERED
            }

            spectating -> MouseModeEntry.NO_MATCH

            else -> MouseModeEntry.TOO_FAR
        }
    }

    /**
     * 更新本人的對局是不是剛開始。
     *
     * @param client 用戶端。
     */
    private fun updateMatchStart(client: Minecraft) {
        val tableId = client.player?.let { stateStore.findTableWhereSeated(it.uuid.toKotlinUuid()) }
        matchStart.update(
            tableId = tableId,
            waiting = tableId != null && stateStore.roomSnapshot(tableId) != null,
            matchId = tableId?.let(stateStore::matchId),
        )
    }

    /**
     * 新的對局開始時依個人設定自動進入，或提示進入的按鍵。每場只做一次，等玩家在牌桌旁而且沒有開著其他畫面。
     * 重新進入遊戲時已經在進行的對局不算開始。
     *
     * @param client 用戶端。
     */
    private fun greet(client: Minecraft) {
        val player = client.player ?: return
        val matchId = runningTable(player)?.let(stateStore::matchId) ?: return
        if (matchId != matchStart.pending || (client.screen != null && client.screen !is PlayerDecisionScreen)) return
        val seat = findSeat(client, player) ?: return
        val condition = conditionOf(client, player, seat, spectating = false, extraReach = 0.0)
        if (!condition.alive || !condition.inReach) return
        matchStart.handled()
        if (config.autoEnterEnabled) {
            enter(client)
        } else if (config.keyHintEnabled && !toggleKey.isUnbound) {
            val key = toggleKey.translatedKeyMessage.copy().withStyle(ChatFormatting.YELLOW)
            player.displayClientMessage(Component.translatable(MinecraftMouseModeKeys.KEY_HINT, key), true)
        }
    }

    /**
     * 更新並保存滑鼠模式的個人設定。沒有改變時不寫檔。保存失敗時設定檔的存取程式會記錄原因，這次對局不受影響。
     *
     * @param change 由目前的設定建立新的設定。
     */
    private fun saveConfig(change: (MouseModeConfig) -> MouseModeConfig) {
        val updated = change(config)
        if (updated != config) configStore.save(configStore.current.copy(mouseMode = updated))
    }

    /** 結束滑鼠模式並保存滾輪調整的遠近。 */
    private fun endSession() {
        if (session == null) return
        keepZoom()
        session = null
        laidHands = null
        projectedHands = null
        notice.clear()
        cancelArranging()
        raisedTiles.select(emptySet(), clock.now())
        blankClicks.reset()
    }

    /**
     * 開啟滑鼠模式的畫面。
     *
     * @param client 用戶端。
     */
    private fun showScreen(client: Minecraft) {
        client.setScreen(MouseModeScreen(this, decisions, info, positions, layoutExamples))
    }

    /**
     * 離開滑鼠模式，把鏡頭還給玩家。
     *
     * @param reason 離開的原因。
     */
    private fun leave(reason: MouseModeLeaveReason) {
        endSession()
        if (reason.movesCamera) camera.target = null else camera.cut()
    }

    /**
     * 本人正在進行的對局所在的牌桌。
     *
     * @param player 本機玩家。
     * @return 牌桌識別碼。沒有進行中的對局時為 null。
     */
    private fun runningTable(player: LocalPlayer): Uuid? = stateStore.findTableWhereSeated(player.uuid.toKotlinUuid())?.takeIf { stateStore.gameSnapshot(it) != null }

    /**
     * 本人在進行中對局的座位。
     *
     * @param client 用戶端。
     * @param player 本機玩家。
     * @return 座位。沒有進行中的對局，或桌子不在已載入的範圍內時為 null。
     */
    private fun findSeat(client: Minecraft, player: LocalPlayer): MouseModeSeat? {
        val tableId = runningTable(player) ?: return null
        val seatIndex = stateStore.gameSnapshot(tableId)?.players?.indexOfFirst { it.id == player.uuid.toKotlinUuid() } ?: return null
        return findSeat(client, tableId, seatIndex)
    }

    /**
     * 一張牌桌上的座位。
     *
     * @param client 用戶端。
     * @param tableId 牌桌識別碼。
     * @param seatIndex 座位索引。
     * @return 座位。桌子沒有對局、沒有這個座位，或不在已載入的範圍內時為 null。
     */
    private fun findSeat(client: Minecraft, tableId: Uuid, seatIndex: Int): MouseModeSeat? {
        val table = findTable(client, tableId) ?: return null
        val yaw = seatYaws(tableId, table)?.getOrNull(seatIndex) ?: return null
        return MouseModeSeat(
            tableId = tableId,
            seatIndex = seatIndex,
            centerX = table.tabletop.x,
            tabletopY = table.tabletop.y,
            centerZ = table.tabletop.z,
            yaw = yaw,
        )
    }

    /**
     * 附近可以旁觀的對局中，要看的牌桌與離玩家最近的一家。
     *
     * @param client 用戶端。
     * @param player 本機玩家。
     * @return 座位。附近沒有可以旁觀的對局時為 null。
     */
    private fun findSpectatedSeat(client: Minecraft, player: LocalPlayer): MouseModeSeat? {
        val tables = stateStore.gameTableIds().filter(stateStore::allowsSpectating).mapNotNull { tableId ->
            findTable(client, tableId)?.tabletop?.let { SpectatedTablePicker.Table(tableId = tableId, centerX = it.x, tabletopY = it.y, centerZ = it.z) }
        }
        val eye = player.eyePosition
        val direction = player.getViewVector(1.0f)
        val viewer = SpectatedTablePicker.Viewer(
            x = eye.x,
            y = eye.y,
            z = eye.z,
            directionX = direction.x,
            directionY = direction.y,
            directionZ = direction.z,
        )
        val end = eye.add(direction.scale(SpectatedTablePicker.MAXIMUM_DISTANCE))
        val block = player.level().clip(ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
        val visibleDistance = if (block.type == HitResult.Type.MISS) SpectatedTablePicker.MAXIMUM_DISTANCE else block.location.distanceTo(eye)
        val table = SpectatedTablePicker.pick(viewer, visibleDistance, tables) ?: return null
        val yaws = findTable(client, table.tableId)?.let { seatYaws(table.tableId, it) } ?: return null
        return findSeat(client, table.tableId, SpectatedTablePicker.nearestSeat(viewer, table, yaws))
    }

    /**
     * 對局所在的麻將桌。
     *
     * @param client 用戶端。
     * @param tableId 牌桌識別碼。
     * @return 麻將桌。桌上還沒有這場對局的東西，或桌子不在已載入的範圍內時為 null。
     */
    private fun findTable(client: Minecraft, tableId: Uuid): MouseModeTable? = client.level?.let { MouseModeTable.find(it, tableId) }

    /**
     * 各家面向桌子中心的角度，依座位索引排列。
     *
     * @param tableId 牌桌識別碼。
     * @param table 對局所在的麻將桌。
     * @return 角度。桌子沒有對局時為 null。
     */
    private fun seatYaws(tableId: Uuid, table: MouseModeTable): List<Double>? {
        val playerCount = stateStore.gameSnapshot(tableId)?.players?.size ?: return null
        return MahjongSeatingTableLayout.seatPlacements(
            layout = MahjongTableSeatLayout.forPlayerCount(playerCount),
            controllerX = table.controllerPos.x,
            controllerY = table.controllerPos.y,
            controllerZ = table.controllerPos.z,
            tableFacing = table.facing,
        ).map { it.yaw.toDouble() }
    }

    /**
     * 玩家這一刻的狀況。
     *
     * @param client 用戶端。
     * @param player 本機玩家。
     * @param seat 所在的座位。
     * @param spectating 是否在旁觀。旁觀時不必摸得到牌，在附近就可以。
     * @param extraReach 判斷距離時多容許的長度。
     * @return 狀況。
     */
    private fun conditionOf(
        client: Minecraft,
        player: LocalPlayer,
        seat: MouseModeSeat,
        spectating: Boolean,
        extraReach: Double,
    ): MouseModePlayerCondition {
        val eye = player.eyePosition
        val reach = extraReach + if (spectating) SpectatedTablePicker.MAXIMUM_DISTANCE else entityInteractionReach(client) ?: 0.0
        val distance = if (spectating) {
            eye.distanceTo(Vec3(seat.centerX, seat.tabletopY, seat.centerZ))
        } else {
            seat.farthestHandDistance(eye.x, eye.y, eye.z)
        }
        return MouseModePlayerCondition(
            alive = !player.isDeadOrDying,
            dimensionId = player.level().dimension().location().toString(),
            x = player.x,
            y = player.y,
            z = player.z,
            hurtTicks = player.hurtTime,
            inReach = distance <= reach,
        )
    }

    /**
     * 更新鏡頭該看什麼。
     *
     * 規則允許胡牌後繼續打時，結算只顯示一小塊面板，鏡頭留在牌桌。
     *
     * @param client 用戶端。
     * @param current 進行中的滑鼠模式。
     * @return 鏡頭該看什麼。
     */
    private fun updateStage(client: Minecraft, current: Session): MouseModeStage {
        val playing = client.level?.entitiesForRendering()
            ?.filterIsInstance<TablePresentationEntity>()
            ?.filter { it.managedTableId == current.seat.tableId && it.displayConfirmed }
            .orEmpty()
        val stage = current.stages.update(
            // 攤開手牌與閃電時留在牌桌，牌起飛才移開，讓玩家看清楚胡了哪張牌。
            showcase = playing.any { it is WinCelebrationShowcaseEntity && it.elapsedTicks(0f) >= ShowcaseTimings.FLIGHT_START_TICK },
            settlement = playing.any {
                when (it) {
                    is ExhaustiveDrawSettlementPresentationEntity -> it.elapsedTicks(0f) >= 0
                    is MatchSettlementPresentationEntity -> it.elapsedTicks(0f) >= 0
                    is WinSettlementPresentationEntity -> !it.isCompact && it.elapsedTicks(0f) >= 0
                    else -> false
                }
            },
        )
        // 流局攤牌時還看得到牌桌，面板出現才調暗。
        val panelShown = playing.any { panel ->
            panel is PagedSettlementPanel && panel.pages().firstOrNull()?.let { panel.elapsedTicks(0f) >= it.startTick } == true
        }
        current.dimmed = stage == MouseModeStage.SETTLEMENT && (current.dimmed || panelShown)
        return stage
    }

    /**
     * 決定鏡頭要停在哪裡，以及自己或正在旁觀的那一家的手牌要不要移到鏡頭前面。
     *
     * 演出與結算開始時手牌先回到桌上立直，攤牌與閃電都在牌真正的位置播放。
     *
     * @param client 用戶端。
     * @param player 本機玩家。
     * @param current 進行中的滑鼠模式。
     * @param stage 鏡頭該看什麼。
     */
    private fun aimCamera(client: Minecraft, player: LocalPlayer, current: Session, stage: MouseModeStage) {
        val orbit = current.orbit?.takeIf { stage != MouseModeStage.SHOWCASE }
        val shot = if (orbit == null) shotOf(client, player, current.seat, stage) else orbitShot(client, player, current.seat, orbit)
        camera.target = shot
        viewedSeat = if (orbit == null) current.seat else current.seat.copy(yaw = orbit.yawDegrees)
        turned = orbit != null
        val playsRound = stage == MouseModeStage.TABLE && playsRound(client, current.seat.tableId)
        val handOwner = if (current.spectating) followWatchedHand(current.seat, enlarged = current.orbit == null) else player.uuid.toKotlinUuid()
        camera.handTarget = if (handOwner != null && playsRound) handCloseUp(client, handOwner, current.seat, shot) else null
        laidHands = if (current.spectating && config.laidHandsEnabled && playsRound) laidHands(current) else null
        projectedHands = if (config.tileProjectionEnabled && playsRound) projectedHands(player, current) else null
    }

    /**
     * 要把透明牌的牌面投影到桌面上的手牌：自己以外的每一家，旁觀時為每一家。
     *
     * @param player 本機玩家。
     * @param current 進行中的滑鼠模式。
     * @return 要投影的手牌。
     */
    private fun projectedHands(player: LocalPlayer, current: Session): ClientHandTileLayoutController.ProjectedHands {
        val ownId = player.uuid.toKotlinUuid().takeUnless { current.spectating }
        val players = stateStore.gameSnapshot(current.seat.tableId)?.players.orEmpty()
        return ClientHandTileLayoutController.ProjectedHands(
            tableId = current.seat.tableId,
            playerIds = players.map { it.id }.filterTo(mutableSetOf()) { it != ownId },
            tabletopY = current.seat.tabletopY,
        )
    }

    /**
     * 旁觀時要攤開平放的手牌：看得到牌面的每一家，不含移到鏡頭前面的那一家。
     *
     * @param current 進行中的旁觀。
     * @return 要攤開的手牌。
     */
    private fun laidHands(current: Session): ClientHandTileLayoutController.TableHands {
        val players = stateStore.gameSnapshot(current.seat.tableId)?.players.orEmpty()
        val watched = players.getOrNull(current.seat.seatIndex)?.id.takeIf { current.orbit == null }
        val returning = watchedHand?.second.takeIf { camera.handProgress > 0.0 }
        return ClientHandTileLayoutController.TableHands(
            tableId = current.seat.tableId,
            playerIds = players.filter { it.showsHand() && it.id != watched && it.id != returning }.mapTo(mutableSetOf()) { it.id },
        )
    }

    /** 是否看得到這一家全部手牌的牌面。 */
    private fun MahjongPlayerSnapshot.showsHand(): Boolean = hand.standingTiles.isNotEmpty() && hand.standingTiles.all { it.face != null }

    /**
     * 自己轉動的鏡頭，退到整張牌桌都看得到的距離。
     *
     * @param client 用戶端。
     * @param player 本機玩家。
     * @param seat 所在的牌桌。
     * @param orbit 轉動到的角度。
     * @return 鏡頭要停在哪裡。
     */
    private fun orbitShot(client: Minecraft, player: LocalPlayer, seat: MouseModeSeat, orbit: TableCameraOrbit): CameraShot {
        val framing = tableFraming(client, min(zoom, maximumZoom), orbit)
        return unblocked(player, framing.distance, clearance = ORBIT_CLEARANCE) {
            framing.shot(seat.centerX, seat.tabletopY, seat.centerZ, seatYaw = orbit.yawDegrees, availableDistance = it)
        }
    }

    /**
     * 旁觀時決定誰的手牌要移到鏡頭前面。換到另一家時，原本那家的手牌先回到桌上，新的一家再移過來。
     *
     * @param seat 正在看的座位。
     * @param enlarged 是否正對著這一家。自己轉動鏡頭時手牌都留在桌上。
     * @return 手牌的主人。看不到牌面，或原本那家的手牌還沒回到桌上時為 null。
     */
    private fun followWatchedHand(seat: MouseModeSeat, enlarged: Boolean): Uuid? {
        val watched = stateStore.gameSnapshot(seat.tableId)?.players?.getOrNull(seat.seatIndex)
            ?.takeIf { enlarged && it.showsHand() }
            ?.let { seat.tableId to it.id }
        if (watched != watchedHand && camera.handProgress <= 0.0) watchedHand = watched
        return watched?.second?.takeIf { watched == watchedHand }
    }

    /**
     * 牌桌是否正在打牌，而不是演出或結算。這段期間才顯示各家的資訊面板。
     *
     * @param client 用戶端。
     * @param tableId 牌桌識別碼。
     * @return 正在打牌時為 true。
     */
    private fun playsRound(client: Minecraft, tableId: Uuid): Boolean = client.level?.entitiesForRendering()
        ?.any { it is MahjongPlayerInfoEntity && it.managedTableId == tableId && !it.isInvisible } == true

    /**
     * 手牌移到鏡頭前面的位置。
     *
     * @param client 用戶端。
     * @param playerId 手牌的主人，本人或正在旁觀的那一家。
     * @param seat 所在的座位。
     * @param shot 鏡頭要停的位置。
     * @return 手牌的位置。沒有手牌時為 null。
     */
    private fun handCloseUp(client: Minecraft, playerId: Uuid, seat: MouseModeSeat, shot: CameraShot): HandCloseUp? {
        val size = handLayout.handSize(seat.tableId, playerId) ?: return null
        handSize = size
        // 鳴出的牌還沒開始移動時先留在原位，等知道副露的位置再一次讓開。
        if (handLayout.awaitsLaidTiles(seat.tableId, playerId)) camera.handTarget?.let { return it }
        // 牌還在移動時沿用上一次的位置，沒有副露時手牌本來就在中間附近。
        seat.handShift(handLayout.standingPositions(seat.tableId, playerId))?.let { handShift = it }
        val (x, z) = seat.handCenterAt(handShift)
        val aspect = aspectOf(client)
        return HandCloseUp.of(
            shot = shot,
            normalShot = tableFraming(client, zoom = 1.0).shot(seat.centerX, seat.tabletopY, seat.centerZ, seat.yaw),
            row = HandCloseUpRow(
                foot = DiceAnimationVector(x, seat.tabletopY, z),
                seatYaw = seat.yaw,
                tiltDegrees = config.handTilt.degrees.toDouble(),
                width = size.width,
                standingReach = size.standingReach,
                drawnReach = size.drawnReach,
                rightReach = size.rightReach,
                tileSize = size.tileSize,
            ),
            baseline = seat.handBaseline,
            obstacles = handLayout.laidTileBoxes(seat.tableId, playerId).mapNotNull { obstacleOf(shot, it, aspect) },
            aspect = aspect,
        )
    }

    /**
     * 一張平放的牌在畫面上的範圍。
     *
     * @param shot 鏡頭要停的位置。
     * @param box 牌的世界範圍。
     * @param aspect 畫面的寬高比例。
     * @return 畫面上的範圍。有一部分在鏡頭後方時為 null。
     */
    private fun obstacleOf(shot: CameraShot, box: AABB, aspect: Double): HandCloseUp.Obstacle? {
        val corners = listOf(box.minX, box.maxX).flatMap { x -> listOf(box.minZ, box.maxZ).map { z -> x to z } }
            .flatMap { (x, z) -> listOf(box.minY, box.maxY).map { y -> shot.screenPosition(x, y, z, aspect) ?: return null } }
        return HandCloseUp.Obstacle(left = corners.minOf { it.first }, bottom = corners.minOf { it.second })
    }

    /**
     * 畫面的寬高比例。
     *
     * @param client 用戶端。
     * @return 寬度除以高度。
     */
    private fun aspectOf(client: Minecraft): Double = client.window.width.coerceAtLeast(1).toDouble() / client.window.height.coerceAtLeast(1)

    /**
     * 依個人設定看著牌桌的鏡頭。
     *
     * @param client 用戶端。
     * @param zoom 放大倍率。
     * @param orbit 自己轉動過的鏡頭。正對著一家時為 null。
     * @return 鏡頭離桌子多遠、看著哪裡。
     */
    private fun tableFraming(client: Minecraft, zoom: Double, orbit: TableCameraOrbit? = null): TableCameraFraming = TableCameraFraming.of(
        view = TableCameraView(
            aspect = aspectOf(client),
            pitchDegrees = config.pitchDegrees.toDouble(),
            zoom = zoom,
        ),
        orbit = orbit,
    )

    /**
     * 從座位看出去的鏡頭。後方有方塊擋住時停在方塊前面。
     *
     * @param client 用戶端。
     * @param player 本機玩家。
     * @param seat 所在的座位。
     * @param stage 鏡頭該看什麼。
     * @return 鏡頭要停在哪裡。
     */
    private fun shotOf(client: Minecraft, player: LocalPlayer, seat: MouseModeSeat, stage: MouseModeStage): CameraShot {
        if (stage == MouseModeStage.SHOWCASE) {
            val framing = PresentationCameraFraming.of(PresentationArea.SHOWCASE, aspectOf(client))
            return unblocked(player, framing.distance) { framing.shot(seat.centerX, seat.tabletopY, seat.centerZ, seat.yaw, availableDistance = it) }
        }
        // 結算面板固定在畫面上，鏡頭留在牌桌。
        val framing = tableFraming(client, min(zoom, maximumZoom))
        return unblocked(player, framing.distance) { framing.shot(seat.centerX, seat.tabletopY, seat.centerZ, seat.yaw, availableDistance = it) }
    }

    /**
     * 讓鏡頭停在擋住視線的方塊前面。
     *
     * @param player 本機玩家。
     * @param distance 沒有東西擋住時，鏡頭離所看的點多遠。
     * @param clearance 從所看的點往鏡頭方向多遠開始找，避開桌子本身。
     * @param shot 最多能離所看的點這麼遠時的鏡頭。
     * @return 沒有被擋住的鏡頭。
     */
    private fun unblocked(player: LocalPlayer, distance: Double, clearance: Double = TABLE_CLEARANCE, shot: (Double) -> CameraShot): CameraShot {
        val free = shot(distance)
        val forward = Vec3.directionFromRotation(free.pose.pitch.toFloat(), free.pose.yaw.toFloat())
        val position = Vec3(free.pose.x, free.pose.y, free.pose.z)
        // 從所看的點往鏡頭方向一點開始找，桌子本身不算擋住。
        val start = position.add(forward.scale(distance - clearance))
        val available = CORNERS.minOf { corner ->
            val from = start.add(corner)
            val hit = player.level().clip(ClipContext(from, position.add(corner), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
            if (hit.type == HitResult.Type.MISS) distance else clearance + hit.location.distanceTo(from)
        }
        return shot(available)
    }

    /**
     * 開關滑鼠模式的按鍵是否還按著。綁在滑鼠按鈕時不會重複送出，一律算已放開。
     *
     * @param client 用戶端。
     * @return 還按著時為 true。
     */
    private fun isKeyHeld(client: Minecraft): Boolean {
        val key = InputConstants.getKey(toggleKey.saveString())
        if (toggleKey.isUnbound || key.type != InputConstants.Type.KEYSYM) return false
        return InputConstants.isKeyDown(client.window.window, key.value)
    }

    private companion object {
        /** 鏡頭離開玩家的視角多少之後，藏起擋在前面的人。 */
        const val HIDING_PROGRESS: Double = 0.5

        /** 百分比換算成倍率。 */
        const val PERCENT: Double = 100.0

        /** 換算成整數百分比時容許的浮點誤差。 */
        const val PERCENT_TOLERANCE: Double = 1e-6

        /** 還沒有手牌時，計算大小用的立牌張數。 */
        const val USUAL_STANDING_TILES: Int = 13

        /** 從桌面往下半格，落在桌子的控制方塊內。 */
        const val HALF_BLOCK: Double = 0.5

        /** 滾輪轉一格的放大倍率。 */
        const val ZOOM_STEP: Double = 1.08

        /** 滾輪停下多久才保存遠近，連續捲動時不會每一格都寫檔。 */
        const val ZOOM_SAVE_TICKS: Int = 10

        /** 對局結束後等終局結算出現的 tick 數，沒有出現就離開。 */
        const val FINISHED_GRACE_TICKS: Int = 40

        /** 進入之後多容許的距離，避免在邊界上稍微移動就離開。 */
        const val LEAVING_REACH: Double = 1.0

        /** 找擋住鏡頭的方塊時，從所看的點往鏡頭方向多遠開始。 */
        const val TABLE_CLEARANCE: Double = 0.4

        /** 自己轉動鏡頭時可以接近平視，要從更遠的地方開始找，才不會把桌子當成擋住。 */
        const val ORBIT_CLEARANCE: Double = 1.2

        /** 鏡頭四周要留的空間，避免貼著牆時看穿方塊。 */
        const val CORNER_OFFSET: Double = 0.1

        /** 找擋住鏡頭的方塊時檢查的位置，為鏡頭周圍的八個角。 */
        val CORNERS: List<Vec3> = listOf(-CORNER_OFFSET, CORNER_OFFSET).flatMap { x ->
            listOf(-CORNER_OFFSET, CORNER_OFFSET).flatMap { y -> listOf(-CORNER_OFFSET, CORNER_OFFSET).map { z -> Vec3(x, y, z) } }
        }
    }
}
