package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.stepFrameStates
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.figure.FigureOpacity
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HandReveal
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayCallVoice
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayCharacterAppearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayHandReveals
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayHighlights
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayWinEffects
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.ReplayTableNotes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongStoolBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.ClientAiCharacterPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneFigure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRenderGuard
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTileGlow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseReplayState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.isDisplayableHistoryFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.isTransparentHistoryFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayDrawnTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayFigureOpacity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayHandRevealMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayPlayerEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySceneNotice
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatHand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatViewState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySound
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySoundCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayStepSequence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayTableTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toHistoryAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModBlocks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.registeredSound
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.mojang.authlib.GameProfile
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.AABB
import java.util.Objects
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 牌譜回放的牌桌場景：依牌面、視角與手牌選擇擺出牌桌與桌邊各家，並播放往後一步時牌的動畫。
 *
 * - 擺好的牌桌與建好的場景在條件相同時沿用，不必每一幀重算。
 * - 動畫播放中暫停播放計時，動畫播完才開始停留。
 *
 * @property session 共用查詢、導航及呈現來源。
 * @property tableDisplays 依牌譜記下的資料畫出的本局資訊、玩家資訊與桌上物件。
 */
internal class HistoryReplayTableScene(
    private val session: HistoryBrowseSession,
    private val tableDisplays: HistoryReplayTableDisplays,
) {
    /** 記錄擺不出牌桌的原因。 */
    private val logger = mahjongCraftLogger(HistoryReplayTableScene::class)

    /** 播放狀態，同一次瀏覽共用。 */
    private val playback = session.replayPlayback

    /** 視角：觀看的玩家初始座位。自由視角為 null。 */
    var viewSeat: Int? = null
        private set

    /** 選某一家的視角時使用的鏡頭。 */
    private val seatCamera = HistoryReplaySeatCamera { session.clientConfig.current.mouseMode }

    /** 選某一家的視角時的手牌。 */
    private val seatHand = HistoryReplaySeatHand()

    /** 正對著的那一家的初始座位，不畫那一家的人物與玩家資訊。自由視角或自己轉動過鏡頭時為 null。 */
    val facedSeat: Int? get() = viewSeat.takeIf { seatCamera.orbit == null }

    /** 這一幀看著牌桌的鏡頭。自由視角時為 null。 */
    val seatShot: CameraShot? get() = seatCamera.shot

    /** 某一家的視角目前的狀態。自由視角或還沒有畫出來時為 null。 */
    val seatView: HistoryReplaySeatViewState?
        get() = seatCamera.shot?.let { shot ->
            HistoryReplaySeatViewState(
                turned = seatCamera.orbit != null,
                yawDegrees = shot.pose.yaw,
                pitchDegrees = shot.pose.pitch,
                distance = shot.focusDistance,
                handProgress = seatHand.progress,
                settled = seatCamera.settled && seatHand.settled,
            )
        }

    /** 上一幀畫出的牌。還沒有畫出來時為 null。 */
    var drawnTiles: HistoryReplayDrawnTiles? = null
        private set

    /** 手牌是否面朝上攤開。否則和對局中一樣立著。切換時停止正在播放的牌動畫。 */
    var handsOpen = false
        set(value) {
            field = value
            animation = null
        }

    /** 自由視角時玩家拖曳轉動的角度。 */
    var yawOffset = 0f

    /** 上次建立場景的條件與結果。 */
    private var sceneCache: Pair<SceneKey, GuideScene?>? = null

    /** 真人玩家的模型，依玩家識別碼保留。換世界時重建。 */
    private val playerEntities = mutableMapOf<String, LivingEntity>()

    /** 最近擺好的牌桌，依條件索引。只留動畫前後兩步需要的份量。 */
    private val arrangements = LinkedHashMap<ArrangementKey, Map<Int, ArrangedTile>?>()

    /** 正在播放的牌動畫。沒有時為 null。 */
    private var animation: HistoryReplayStepSequence? = null

    /** 正在播放的牌動畫每一段結束時的牌面，依傳入動畫的段落順序。牌面素材依目前這一段取用。 */
    private var animationStates: List<HistoryRoundStateDto> = emptyList()

    /** 上一幀顯示的局序號與步數。 */
    private var shownStep: Pair<Int, Int>? = null

    /** 上一幀顯示的牌面。 */
    private var shownState: HistoryRoundStateDto? = null

    /** 上一幀的時間，用來推進動畫。 */
    private var lastFrameAt: Duration? = null

    /** 各家人物目前的不透明度，依初始座位。切換顯示方式或轉動鏡頭時往新的值淡入淡出。 */
    private val figureAlpha = mutableMapOf<Int, Float>()

    /** 上一幀到這一幀經過的時間，供淡入淡出使用。 */
    private var frameElapsed = Duration.ZERO

    /** 是否正在播放牌的動畫。 */
    val animating: Boolean get() = animation != null

    /** 已經擺出牌桌的局序號與步數。 */
    private var drawnStep: Pair<Int, Int>? = null

    /** 自動播放或按下一步要前進到的局序號與步數，到達時播放宣告語音。沒有或已經播放時為 null。 */
    private var voicedStep: Pair<Int, Int>? = null

    /**
     * 改變視角。選同一家時，轉動過的鏡頭回到正對著那一家。
     *
     * @param seat 觀看的玩家初始座位。自由視角為 null。
     */
    fun view(seat: Int?) {
        // 自由視角直接以攤開的姿態擺牌，某一家的視角則在原位攤平，兩種擺法不能在同一段動畫中交換。
        if (handsOpen && (seat == null) != (viewSeat == null)) animation = null
        viewSeat = seat
        if (seat == null) leaveSeatView() else seatCamera.straighten()
    }

    /**
     * 在某一家的視角拖曳轉動鏡頭。自由視角時沒有作用。
     *
     * @param right 往右拖曳的 GUI 像素。
     * @param down 往下拖曳的 GUI 像素。
     */
    fun turnBy(right: Double, down: Double) {
        val yaw = session.controller.state.value.replay?.state?.let(::viewedSeatYaw) ?: return
        seatCamera.turnBy(seatYaw = yaw.toDouble(), right = right, down = down)
    }

    /**
     * 在某一家的視角放大或縮小。
     *
     * @param amount 捲動量，往上為正、放大。
     */
    fun zoomBy(amount: Double) = seatCamera.zoomBy(amount)

    /**
     * 在某一家的視角改變往下看的角度。
     *
     * @param amount 捲動量，往上為正、從更高的地方往下看。
     */
    fun tiltBy(amount: Double) = seatCamera.tiltBy(amount)

    /** 離開某一家的視角，下一次選一家時從頭開始。 */
    private fun leaveSeatView() {
        seatCamera.leave()
        seatHand.leave()
    }

    /**
     * 記下接下來的換步是自動播放或按下一步，到達時播放宣告語音。其他換步方式不播放。
     *
     * @param roundNumber 局序號。
     * @param step 要前進到的步數。
     */
    fun voiceStep(roundNumber: Int, step: Int) {
        voicedStep = roundNumber to step
    }

    /**
     * 目前這一步是否已經擺出牌桌，動畫也播完了。
     *
     * @param replay 目前回放。
     * @return 已經擺出且沒有動畫時為 true。
     */
    fun isSettled(replay: HistoryBrowseReplayState): Boolean = animation == null && replay.state != null && drawnStep == replay.roundNumber to replay.step

    /**
     * 取得牌面後仍擺不出牌桌時的說明，例如規則還在讀取、這台電腦沒有裝這套規則或這一步擺不出來。
     *
     * @param state 目前牌面。
     * @return 說明文字。
     */
    fun notice(state: HistoryRoundStateDto): Component {
        val browse = session.controller.state.value
        val key = HistoryReplaySceneNotice.key(
            ruleInstalled = session.ruleInstalled(browse.summary?.detail?.summary?.ruleId),
            rulesStatus = browse.ruleSettings?.takeIf { it.matchId == state.identity.matchId }?.status,
            moduleResolved = session.ruleModule(state) != null,
            hasNotes = tableDisplays.notes(state) != null,
        )
        return Component.translatable(key)
    }

    /** 最近一次 [build] 擺出的牌桌。還沒擺過時為空。 */
    private var drawnArrangement: Map<Int, ArrangedTile> = emptyMap()

    /**
     * 依目前牌面、視角與手牌選擇建立場景。牌在動畫中時每一幀依動畫重畫，否則條件相同時沿用上次的結果。
     *
     * @param state 目前牌面。
     * @param hoveredTile 滑鼠指著的牌的局內牌索引。沒有指著牌，或拖曳場景、清單展開時為 null。
     * @param aspect 場景範圍的寬度除以高度。
     * @return 場景。規則設定還沒讀到或牌譜缺少擺牌資料時為 null。
     */
    fun build(state: HistoryRoundStateDto, hoveredTile: Int?, aspect: Double): GuideScene? {
        val arranged = arrangement(state) ?: return null
        drawnArrangement = arranged
        drawnStep = shownStep
        val (figures, players) = seatedPlayers(state)
        val entities = players + tableDisplays.tableProps(state, arranged)
        val tileScale = session.ruleModule(state)?.let { session.tileLayoutProfiles.profileFor(it.id).tileScale } ?: 1.0
        animation?.let { running ->
            val effects = running.winEffects().takeIf { session.replayVisibility.winEffect }.orEmpty()
            val faces = animationStates.getOrNull(running.segmentIndex) ?: state
            val built = HistoryReplayScene.build(state.players.size, running.placements(), running.samples(), figures, entities, effects, tileScale) { index ->
                assetKey(faces, index)
            }
            val viewed = withTableTiles(built, state, faces, running.arrangement, aspect)
            return withGlows(withDrawnDiscards(withPanels(viewed, state, arranged), state), state, arranged, hoveredTile)
        }
        val key = SceneKey(state = state, arranged = arranged, figures = figures, entities = entities)
        val built = sceneCache?.takeIf { it.first == key }?.second
            ?: HistoryReplayScene.build(state.players.size, arranged, emptyMap(), figures, entities, emptyList(), tileScale) { index -> assetKey(state, index) }
        sceneCache = key to built
        val viewed = withTableTiles(built, state, state, arranged, aspect)
        return withGlows(withDrawnDiscards(withPanels(viewed, state, arranged), state), state, arranged, hoveredTile)
    }

    /**
     * 依可見性設定藏起牌牆、染紅會放銃的手牌、投影透明牌，並套用某一家的視角。
     *
     * @param scene 場景。
     * @param state 目前牌面。
     * @param faces 這一刻的牌面。動畫中為目前這一段結束時的牌面。
     * @param arranged 這一刻的擺放。動畫中為目前這一段結束時的擺放。
     * @param aspect 場景範圍的寬度除以高度。
     * @return 套用後的場景。
     */
    private fun withTableTiles(
        scene: GuideScene,
        state: HistoryRoundStateDto,
        faces: HistoryRoundStateDto,
        arranged: Map<Int, ArrangedTile>,
        aspect: Double,
    ): GuideScene {
        val visibility = session.replayVisibility
        val faceDownWall = HistoryReplayTableTiles.hiddenWall(arranged)
        val dealIn = tableDisplays.dealInTiles(state) - animation?.pendingTiles.orEmpty()
        val marked = if (dealIn.isEmpty()) scene else scene.copy(tiles = scene.tiles.map { if (it.key in dealIn) it.copy(reddened = true) else it })
        val shown = if (visibility.wall) marked else marked.copy(tiles = marked.tiles.filter { it.key !in faceDownWall })
        val viewed = withSeatView(shown, state, faces, arranged, aspect)
        val tileSize = session.ruleModule(state)?.let { session.tileLayoutProfiles.profileFor(it.id).tileSize }
        val projections = if (!visibility.tileProjection || tileSize == null) {
            emptyList()
        } else {
            HistoryReplayTableTiles.projections(
                tiles = shown.tiles,
                arranged = arranged,
                tileSize = tileSize,
                facedPlayerId = facedSeat?.let(HistoryReplayArrangement::playerId),
                isTransparent = { faces.tileCatalog.getOrNull(it)?.isTransparentHistoryFace() == true },
                onTable = { if (viewSeat == null) it.transform() else seatHand.onTable(it) },
            )
        }
        drawnTiles = HistoryReplayDrawnTiles(
            faceDownWallTiles = shown.tiles.count { it.key in faceDownWall },
            faceUpWallTiles = shown.tiles.count { tile ->
                val placed = arranged[tile.key] ?: return@count false
                placed.pose == TilePose.FACE_UP && (placed.row.region == TileRegion.WALL || placed.row.region == TileRegion.RESERVED)
            },
            projectedTiles = projections.size,
            dealInTiles = shown.tiles.count { it.reddened },
        )
        return if (projections.isEmpty()) viewed else viewed.copy(tileProjections = projections)
    }

    /**
     * 讓牌發光，條件與顏色與對局中相同：
     *
     * - 最後打出、仍留在牌河的牌：規則開啟這項標示、玩家的顯示設定也開著時，牌落地後持續發光。
     * - 滑鼠指著的牌與相同的牌：玩家的同種牌提示開著時以呼吸光發亮。看不到牌面的牌不算，拖曳場景時不亮。
     *
     * 動畫播放中只有正在移動的牌不參與，其他牌照常發光，播放時不會每一步閃一下。
     *
     * @param scene 場景。
     * @param state 目前牌面。
     * @param arranged 擺好的牌桌。
     * @param hoveredTile 滑鼠指著的牌的局內牌索引。沒有時為 null。
     * @return 套上發光的場景。
     */
    private fun withGlows(scene: GuideScene, state: HistoryRoundStateDto, arranged: Map<Int, ArrangedTile>, hoveredTile: Int?): GuideScene {
        val module = session.ruleModule(state) ?: return scene
        val visibility = session.clientConfig.current.presentationVisibility
        val moving = animation?.movingTiles.orEmpty()
        val latest = HistoryReplayHighlights.latestDiscard(
            discardOrder = state.discardOrder,
            discards = state.players.flatMap { it.discards },
            roundOver = state.outcome != null,
        )?.takeIf { it !in moving && visibility.latestDiscardHighlightEnabled && session.tileLayoutProfiles.profileFor(module.id).highlightsLatestDiscard }
        val target = hoveredTile.takeIf { visibility.matchingTileHighlightEnabled }
        val interpretation = module.createTileInterpretationPolicy()
        val visible = arranged.filterValues { it.pose != TilePose.FACE_DOWN }.keys - moving
        val canonical = { index: Int ->
            state.tileCatalog.getOrNull(index)?.takeIf { it.isDisplayableHistoryFace() }?.let { interpretation.canonicalize(it.tile.toDomain()) }
        }
        val matching = target?.takeIf { it in visible }?.let { HistoryReplayHighlights.matching(it, visible, canonical) }
        if (latest == null && matching == null) return scene
        val lit = target?.takeIf { matching != null && canonical(it) != null }
        return scene.copy(
            tiles = scene.tiles.map { tile ->
                val glow = when (tile.key) {
                    null -> null
                    lit -> GuideSceneTileGlow.TARGET
                    in matching.orEmpty() -> GuideSceneTileGlow.MATCHING
                    latest -> GuideSceneTileGlow.LATEST_DISCARD
                    else -> null
                }
                if (glow == null) tile else tile.copy(glow = glow)
            },
        )
    }

    /**
     * 把牌河中摸切的牌調暗。可見性設定關掉時不變。動畫播放中正在移動的牌落地後才變暗。
     *
     * @param scene 場景。
     * @param state 目前牌面。
     * @return 調暗後的場景。
     */
    private fun withDrawnDiscards(scene: GuideScene, state: HistoryRoundStateDto): GuideScene {
        if (!session.replayVisibility.drawnDiscards) return scene
        val dimmed = HistoryReplayHighlights.drawnDiscards(state.players.flatMap { it.discards }) - animation?.pendingTiles.orEmpty()
        return if (dimmed.isEmpty()) scene else scene.copy(tiles = scene.tiles.map { if (it.key in dimmed) it.copy(dimmed = true) else it })
    }

    /**
     * 加上桌面局況面板。自由視角另外加上浮在牌桌上方的本局資訊與玩家資訊，某一家的視角改由 [seatPanels] 固定在畫面上。
     *
     * @param scene 場景。
     * @param state 目前牌面。
     * @param arranged 擺好的牌桌。
     * @return 加上面板的場景。
     */
    private fun withPanels(scene: GuideScene, state: HistoryRoundStateDto, arranged: Map<Int, ArrangedTile>): GuideScene {
        val status = scene.copy(tableStatus = tableDisplays.tableStatus(state, arranged))
        if (viewSeat != null) return status
        return status.copy(
            roundInfo = tableDisplays.roundInfo(state),
            playerInfo = tableDisplays.playerInfo(state) { seat -> session.seatName(state.identity, seat) },
        )
    }

    /** 某一家的視角中移到鏡頭前面的手牌在畫面上的範圍，固定在畫面上的資訊讓開它。手牌在桌上時為 null。 */
    val handArea: HistoryReplaySeatCamera.HandArea? get() = seatCamera.handArea.takeIf { facedSeat != null }

    /**
     * 某一家的視角中固定在畫面上的資訊。正在翻開的牌落定後才列出。先呼叫 [build] 擺出這一幀的牌桌。
     *
     * @param state 目前牌面。
     * @return 資訊。自由視角時為 null。
     */
    fun seatPanels(state: HistoryRoundStateDto): HistoryReplaySeatPanels.Content? {
        val viewed = viewSeat ?: return null
        val arranged = drawnArrangement
        val moving = animation?.movingTiles.orEmpty()
        val faceUp = (state.wallTiles + state.reservedTiles).filter { it !in moving && arranged[it]?.pose == TilePose.FACE_UP }
        return tableDisplays.seatPanels(state, viewed, faceUp.mapNotNull { assetKey(state, it) }) { seat -> session.seatName(state.identity, seat) }
    }

    /**
     * 坐在桌邊的各家，都坐在自己的凳子上面向桌子。
     *
     * - AI 照該場保存的角色外觀畫出。內建機器人用保存的牌面。
     * - 其他角色用該角色的預覽模型。模型還沒建立、沒有對應的預覽能力或繪製失敗時改畫內建機器人。
     * - 屁股底面貼齊凳面，高度依該種實體登記的坐姿高度，與對局中相同。
     * - 真人玩家以玩家模型畫出。
     * - 這一步打出牌的玩家在牌的動畫開頭揮一次手。
     *
     * @param state 目前牌面。
     * @return 內建機器人外觀的角色與以原版繪製器畫出的模型。
     */
    private fun seatedPlayers(state: HistoryRoundStateDto): Pair<List<GuideSceneFigure>, List<GuideSceneEntity>> {
        val world = Minecraft.getInstance().level ?: return emptyList<GuideSceneFigure>() to emptyList()
        if (playerEntities.values.any { it.level() !== world }) playerEntities.clear()
        val seats = MahjongSeatingTableLayout.seatPlacements(
            layout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
        )
        val seatTopY = (ModBlocks.woodenMahjongStool as MahjongStoolBlock).design.seatHeight
        val feetY = seatTopY - MahjongStoolSeatGeometry.SEATED_BOTTOM_HEIGHT
        val summary = session.controller.state.value.summary?.detail?.summary
        val figures = mutableListOf<GuideSceneFigure>()
        val entities = mutableListOf<GuideSceneEntity>()
        state.players.forEachIndexed { index, player ->
            val seat = seats.getOrNull(index) ?: return@forEachIndexed
            val swing = animation?.swingProgress(player.initialSeatIndex) ?: 0f
            val alpha = figureAlpha(player.initialSeatIndex, seat.yaw)
            val playerId = state.identity.players.firstOrNull { it.initialSeatIndex == player.initialSeatIndex }?.playerId
            val participant = playerId?.let { id -> summary?.participants?.firstOrNull { it.playerId.equals(id, ignoreCase = true) } }
            val uuid = playerId?.let { parseCanonicalUuidOrNull(it) }
            if (participant?.aiStrategyId != null || uuid == null) {
                val character = uuid?.let { session.participants.character(it, summary?.matchId) }
                val model = character?.takeIf { HistoryReplayCharacterAppearance.usesPreviewModel(it.definition) }?.let(session.characterPreviews::sceneModel)
                if (character != null && model != null) {
                    entities += GuideSceneEntity(
                        entity = model,
                        x = seat.x,
                        y = seatTopY - session.sittingHeights.heightOf(BuiltInRegistries.ENTITY_TYPE.getKey(model.type).toString()),
                        z = seat.z,
                        yaw = seat.yaw,
                        seated = true,
                        guard = CharacterModelGuard(session.characterPreviews, character),
                        swingProgress = swing,
                        alpha = alpha,
                    )
                } else {
                    val face = HistoryReplayCharacterAppearance.botFace(character?.definition)
                    figures += GuideSceneFigure(
                        faceAssetKey = face,
                        x = seat.x,
                        y = feetY,
                        z = seat.z,
                        yaw = seat.yaw,
                        seated = true,
                        swingProgress = swing,
                        alpha = alpha,
                    )
                }
            } else {
                val entity = playerEntities.getOrPut(playerId) { playerEntity(world, uuid) }
                entities += GuideSceneEntity(
                    entity = entity,
                    x = seat.x,
                    y = feetY,
                    z = seat.z,
                    yaw = seat.yaw,
                    seated = true,
                    swingProgress = swing,
                    alpha = alpha,
                )
            }
        }
        return figures to entities
    }

    /**
     * 一家人物這一幀的不透明度：依可見性設定、視角與鏡頭方向得到目標值，再從上一幀的值淡入淡出過去。
     *
     * @param initialSeat 初始座位。
     * @param seatYaw 座位面向桌子的朝向。
     * @return 0 到 1 之間的不透明度。
     */
    private fun figureAlpha(initialSeat: Int, seatYaw: Float): Float {
        val target = HistoryReplayFigureOpacity.target(
            visibility = session.replayVisibility.figure(initialSeat),
            viewed = initialSeat == facedSeat,
            seatYaw = seatYaw,
            cameraYaw = cameraYaw(),
        )
        val alpha = figureAlpha[initialSeat]?.let { FigureOpacity.approach(it, target, frameElapsed) } ?: target
        figureAlpha[initialSeat] = alpha
        return alpha
    }

    /**
     * 場景鏡頭目前的水平角度：正對某一家時是那一家座位朝向轉半圈，轉動過鏡頭時依轉到的方向，自由視角是預設角度加上
     * 拖曳轉動的角度。
     *
     * @return 水平角度。
     */
    private fun cameraYaw(): Float {
        val free = HistoryReplayScene.VIEW_YAW + yawOffset
        val seatYaw = session.controller.state.value.replay?.state?.let(::viewedSeatYaw) ?: return free
        return (seatCamera.orbit?.yawDegrees?.toFloat() ?: seatYaw) - HALF_TURN
    }

    /**
     * 正在看的那一家面向桌子中心的角度。
     *
     * @param state 牌面。
     * @return 角度。自由視角，或牌面中沒有這一家時為 null。
     */
    private fun viewedSeatYaw(state: HistoryRoundStateDto): Float? {
        val index = state.players.indexOfFirst { it.initialSeatIndex == viewSeat }.takeIf { it >= 0 } ?: return null
        return MahjongSeatingTableLayout.seatPlacements(
            layout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
            controllerX = 0,
            controllerY = 0,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
        ).getOrNull(index)?.yaw
    }

    /**
     * 建立不在世界中的玩家模型，外觀與牌譜頭像相同，並開始載入玩家的皮膚。
     *
     * @param world 目前客戶端世界。
     * @param playerId 玩家識別碼。
     * @return 玩家模型。
     */
    private fun playerEntity(world: ClientLevel, playerId: Uuid): LivingEntity {
        val profiles = session.playerProfiles
        profiles.requestResolve(playerId)
        val profile = profiles.knownProfile(playerId) ?: GameProfile(playerId.toJavaUuid(), UNKNOWN_PROFILE_NAME)
        return HistoryReplayPlayerEntity(world, playerId, profile, profiles)
    }

    /**
     * 局內牌索引對應的牌面素材。
     *
     * @param state 目前牌面。
     * @param index 局內牌索引。
     * @return 素材。看不到牌面時為 null。
     */
    private fun assetKey(state: HistoryRoundStateDto, index: Int): String? = state.tileCatalog.getOrNull(index)?.toHistoryAssetKey(session.tileAssets, session.networkRegistries)

    /**
     * 擺出整桌的牌：手牌依規則排好，依目前的手牌選擇立著或攤開，攤牌的玩家照對局中倒下或蓋下。某一家的視角一律立著，
     * 要攤開的手牌由 [HistoryReplaySeatHand] 在原位攤平。最近兩份牌面的結果留著，
     * 動畫的前後兩步不必重算。
     *
     * @param state 牌面。
     * @return 依局內牌索引的擺放。規則設定還沒讀到或牌譜缺少擺牌資料時為 null。
     */
    private fun arrangement(state: HistoryRoundStateDto): Map<Int, ArrangedTile>? {
        val module = session.ruleModule(state) ?: return null
        val key = ArrangementKey(state = state, module = module, handsOpen = handsOpen && viewSeat == null, eventPages = session.controller.state.value.replay?.eventPages)
        if (key in arrangements) return arrangements[key]
        val built = arrange(state, module, unsortedAfter = null)
        arrangements[key] = built
        while (arrangements.size > ARRANGEMENT_CACHE_SIZE) arrangements.remove(arrangements.keys.first())
        return built
    }

    /**
     * 擺出整桌的牌，不經過快取。
     *
     * @param state 牌面。
     * @param module 這場對局的規則模組。
     * @param unsortedAfter 前一段的擺放與這一段整理手牌的玩家初始座位，用來把還沒理過的牌接在立牌最右邊，與對局中相同。
     *   手牌全部理好時為 null。
     * @return 依局內牌索引的擺放。牌譜缺少擺牌資料時為 null。
     */
    private fun arrange(
        state: HistoryRoundStateDto,
        module: MahjongRuleModule<*>,
        unsortedAfter: Pair<Map<Int, ArrangedTile>, Set<Int>>?,
    ): Map<Int, ArrangedTile>? {
        val sorted = session.replayState(state)
        val notes = tableDisplays.notes(state) ?: return null
        val handPoses = HistoryReplayHandReveals.handPoses(sorted, reveals(sorted, notes))
        return runCatching {
            HistoryReplayArrangement.arrange(
                state = sorted,
                notes = notes,
                module = module,
                tileLayout = session.tileLayoutProfiles.profileFor(module.id),
                passingAreaIds = session.tileLayoutProfiles.passingAreaIdsFor(module.id),
                openHands = handsOpen && viewSeat == null,
                sidewaysMarker = { session.discardMarkers.find(it)?.sideways == true },
                handPoses = handPoses,
                unsortedTiles = unsortedAfter?.let { (previous, sortedSeats) -> HistoryReplayArrangement.unsortedAfter(previous, sorted, notes, sortedSeats) }.orEmpty(),
            )
        }.onFailure { logger.warn("Replay table arrangement failed for round {} at {}", state.roundNumber, state.position, it) }.getOrNull()
    }

    /**
     * 套用某一家的視角：鏡頭與手牌和滑鼠模式旁觀時相同，只改變看到的樣子，牌在桌上的位置不變。自由視角時不變。
     *
     * @param scene 場景。
     * @param state 目前牌面。
     * @param faces 這一刻的牌面。動畫中為目前這一段結束時的牌面。
     * @param arranged 這一刻的擺放。動畫中為目前這一段結束時的擺放。
     * @param aspect 場景範圍的寬度除以高度。
     * @return 套用視角後的場景。
     */
    private fun withSeatView(
        scene: GuideScene,
        state: HistoryRoundStateDto,
        faces: HistoryRoundStateDto,
        arranged: Map<Int, ArrangedTile>,
        aspect: Double,
    ): GuideScene {
        val viewed = viewSeat
        val yaw = viewedSeatYaw(state)
        val tabletopY = arranged.values.minOfOrNull { it.placement.y }
        val module = session.ruleModule(state)
        if (viewed == null || yaw == null || tabletopY == null || module == null) return scene
        val tileSize = session.tileLayoutProfiles.profileFor(module.id).tileSize
        val seat = MouseModeSeat(
            tableId = Uuid.NIL,
            seatIndex = viewed,
            centerX = TABLE_CENTER,
            tabletopY = tabletopY,
            centerZ = TABLE_CENTER,
            yaw = yaw.toDouble(),
        )
        val own = arranged.values.filter { it.row.ownerId == HistoryReplayArrangement.playerId(viewed) }
        val handSize = ClientHandTileLayoutController.HandSize.of(
            standing = own.count { it.row.region == TileRegion.HAND },
            melds = faces.players.firstOrNull { it.initialSeatIndex == viewed }?.melds?.size ?: 0,
            size = tileSize,
        )
        seatCamera.advance(seat = seat, aspect = aspect, handSize = handSize, elapsed = frameElapsed)
        val laidTiles = own.filter { it.pose != TilePose.UPRIGHT && (it.row.region == TileRegion.MELD || it.row.region == TileRegion.SET_ASIDE) }.map {
            val (x, y, z) = it.placement
            AABB(x - tileSize.height / 2, y, z - tileSize.height / 2, x + tileSize.height / 2, y + tileSize.depth, z + tileSize.height / 2)
        }
        val frame = HistoryReplaySeatHand.Frame(
            arranged = arranged,
            tileSize = tileSize,
            closeUpSeat = viewed.takeIf { seatCamera.orbit == null },
            handsLaid = handsOpen,
            tilt = session.clientConfig.current.mouseMode.handTilt.degrees.toFloat(),
            elapsed = frameElapsed,
            ticks = frameElapsed.toDouble(DurationUnit.SECONDS) * TICKS_PER_SECOND * playback.speed.multiplier,
        )
        val tiles = seatHand.apply(scene.tiles, frame) { row ->
            seatCamera.handOffset(
                seat = seat,
                aspect = aspect,
                handSize = handSize,
                shift = seat.handShift(row.map { it.placement.x to it.placement.z }) ?: 0.0,
                laidTiles = laidTiles,
            )
        }
        return if (tiles === scene.tiles) scene else scene.copy(tiles = tiles)
    }

    /**
     * 推進牌的動畫：顯示的牌面往後一步時播放這一步的動畫，其他換步直接切換。動畫中播放計時暫停，動畫播完才開始停留。
     *
     * @param replay 目前回放。
     * @param now 目前時間。
     */
    fun advance(replay: HistoryBrowseReplayState?, now: Duration) {
        val elapsed = lastFrameAt?.let { now - it } ?: Duration.ZERO
        lastFrameAt = now
        frameElapsed = elapsed
        animation?.let { running ->
            // 已經換到別步時直接停止，不再播放原本那一步剩下的聲音。
            val current = running.roundNumber == replay?.roundNumber && running.toStep == replay.step
            if (current) running.advance(elapsed.toDouble(DurationUnit.SECONDS) * TICKS_PER_SECOND * playback.speed.multiplier).forEach(::playSound)
            if (!current || running.finished) animation = null
        }
        // 離開要播放語音的那一步後，再回到那一步也不播放。牌面還在載入時也要取消。
        if (voicedStep != replay?.let { it.roundNumber to it.step }) voicedStep = null
        val state = replay?.state ?: return
        val shown = replay.roundNumber to replay.step
        val previous = shownState
        if (shown != shownStep) {
            val forward = shownStep?.first == replay.roundNumber && replay.step == (shownStep?.second ?: 0) + 1
            animation = previous?.takeIf { forward }?.let { startAnimation(replay.roundNumber, replay.step, it, state) }
            if (animation == null) seatHand.jump()
            shownStep = shown
            shownState = state
        }
        // 換步時交易還沒取得，或沒有動畫可以搭配時，取得交易後直接播放。
        takeCalls(shown, state).forEach { playSound(callSound(it)) }
        if (animation != null) playback.hold(now)
    }

    /**
     * 建立往後一步的動畫。這一步的交易在對局中分成幾段呈現時，依序播放每一段，最後一段接到這一步結束時的牌面；
     * 攤牌與胡牌特效放在最後一段。宣告語音在宣告的牌離開手牌的那一段開始時播放；沒有牌要動時由 [advance] 直接播放。
     *
     * 中間段落的手牌姿態沿用這一步開始時的牌面，攤牌在最後一段才開始。
     *
     * @param roundNumber 局序號。
     * @param toStep 動畫結束時的步數。
     * @param before 這一步開始時的牌面。
     * @param after 這一步結束時的牌面。
     * @return 動畫。擺不出牌桌或沒有牌要動時為 null。
     */
    private fun startAnimation(roundNumber: Int, toStep: Int, before: HistoryRoundStateDto, after: HistoryRoundStateDto): HistoryReplayStepSequence? {
        val module = session.ruleModule(after) ?: return null
        val tileSize = session.tileLayoutProfiles.profileFor(module.id).tileSize
        val frames = after.stepFrameStates().map { it.copy(position = before.position) }
        // 中間段落與對局中一樣追蹤還沒理過的牌，例如換牌收到的牌先接在最右邊，理牌那一段才排進去。
        val arranged = mutableListOf(arrangement(before) ?: return null)
        frames.zip(after.stepFrames) { frame, encoded ->
            arranged += arrange(frame, module, unsortedAfter = arranged.last() to encoded.sortedSeats) ?: return null
        }
        arranged += arrangement(after) ?: return null
        val segments = arranged.zipWithNext().mapIndexed { index, (from, to) ->
            val last = index == arranged.lastIndex - 1
            HistoryReplayAnimation(
                roundNumber = roundNumber,
                toStep = toStep,
                before = from,
                after = to,
                reveals = if (last) newReveals(before, after) else emptyList(),
                tileSize = tileSize,
                winningTiles = if (last && session.replayVisibility.winEffect) HistoryReplayWinEffects.winningTiles(transactions(after), toStep) else emptyList(),
            )
        }
        animationStates = frames + after
        if (segments.all { it.durationTicks <= 0 }) return null
        val calls = takeCalls(roundNumber to toStep, after).groupBy(
            keySelector = { HistoryReplayStepSequence.segmentLeavingHand(it.tiles, arranged) },
            valueTransform = ::callSound,
        )
        return HistoryReplayStepSequence(roundNumber = roundNumber, toStep = toStep, segments = segments, calls = calls)
    }

    /**
     * 取出一步還沒播放的宣告語音，每一步只取出一次。
     *
     * @param shown 局序號與步數。
     * @param state 這一步的牌面。
     * @return 宣告語音。不是自動播放或按下一步到達、已經取出，或這一步的交易還沒取得時為空。
     */
    private fun takeCalls(shown: Pair<Int, Int>, state: HistoryRoundStateDto): List<HistoryReplayCallVoice> {
        if (voicedStep != shown) return emptyList()
        val module = session.ruleModule(state) ?: return emptyList()
        val transactions = transactions(state)
        if (transactions.none { it.index == shown.second - 1 }) return emptyList()
        voicedStep = null
        return session.callVoices.voicesOf(module.id, transactions, shown.second)
    }

    /**
     * 宣告語音的聲音。
     *
     * @param voice 宣告語音。
     * @return 聲音。
     */
    private fun callSound(voice: HistoryReplayCallVoice): HistoryReplaySound = HistoryReplaySound(
        category = HistoryReplaySoundCategory.CALLS,
        soundId = voice.presentation.soundId,
        volume = voice.presentation.volume,
        pitch = voice.presentation.pitch,
    )

    /**
     * 每一家手牌在這一步的攤牌方式。
     *
     * @param state 依規則排好手牌的牌面。
     * @param notes 這一步的呈現附註。
     * @return 依玩家在牌面中的位置。沒有攤牌的玩家不列入。
     */
    private fun reveals(state: HistoryRoundStateDto, notes: ReplayTableNotes): Map<Int, HandReveal> {
        val step = when (val position = state.position) {
            HistoryRoundPositionDto.Initial -> 0
            is HistoryRoundPositionDto.AfterTransaction -> position.index + 1
        }
        val transactions = transactions(state)
        return HistoryReplayHandReveals.reveals(
            state = state,
            notes = notes,
            winners = HistoryReplayHandReveals.revealedWinners(transactions, step),
            standingWinners = HistoryReplayHandReveals.standingWinners(transactions, step),
        )
    }

    /**
     * 牌面所屬那一局目前讀到的交易。
     *
     * @param state 牌面。
     * @return 依序的交易。回放已經換到別局時為空。
     */
    private fun transactions(state: HistoryRoundStateDto): List<HistoryReplayTransactionDto> = session.controller.state.value.replay
        ?.takeIf { it.state?.identity == state.identity }
        ?.eventPages?.flatMap { it.transactions }.orEmpty()

    /**
     * 往後一步時開始攤牌的手牌。
     *
     * @param before 這一步開始時的牌面。
     * @param after 這一步結束時的牌面。
     * @return 開始攤牌的手牌。沒有時為空。
     */
    private fun newReveals(before: HistoryRoundStateDto, after: HistoryRoundStateDto): List<HistoryReplayHandRevealMotion> {
        val sortedBefore = session.replayState(before)
        val sortedAfter = session.replayState(after)
        val notesBefore = tableDisplays.notes(before) ?: return emptyList()
        val notesAfter = tableDisplays.notes(after) ?: return emptyList()
        val previous = reveals(sortedBefore, notesBefore)
        return reveals(sortedAfter, notesAfter).filter { (index, reveal) -> previous[index] != reveal }.map { (index, reveal) ->
            val player = sortedAfter.players[index]
            HistoryReplayHandRevealMotion(
                tiles = if (reveal is HandReveal.WinningTile) listOf(reveal.winningTile) else player.handTiles + listOfNotNull(player.lastDrawn),
                reveal = reveal,
                flippedClosedKanTiles = if (reveal is HandReveal.Win) HistoryReplayHandReveals.flippedClosedKanTiles(player) else emptyList(),
            )
        }
    }

    /**
     * 在客戶端播放回放的聲音，不屬於任何位置。音效清單中關掉的種類與隱藏的胡牌特效不播放。
     *
     * @param sound 聲音。
     */
    private fun playSound(sound: HistoryReplaySound) {
        if (!session.replaySounds.isOn(sound.category)) return
        if (sound.category == HistoryReplaySoundCategory.WIN_EFFECT && !session.replayVisibility.winEffect) return
        val event = Identifier.tryParse(sound.soundId)?.let(::registeredSound) ?: return
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(event, sound.pitch, sound.volume))
    }

    /**
     * 決定場景內容的條件。相同時沿用上次建立的場景。
     *
     * @property state 牌面。
     * @property arranged 擺好的牌桌。
     * @property figures 內建機器人外觀的角色。
     * @property entities 以原版繪製器畫出的模型。
     */
    private data class SceneKey(
        val state: HistoryRoundStateDto,
        val arranged: Map<Int, ArrangedTile>,
        val figures: List<GuideSceneFigure>,
        val entities: List<GuideSceneEntity>,
    )

    /**
     * 隔離角色預覽模型的繪製失敗。失敗後該角色在等待重試期間改畫內建機器人。
     *
     * @property previews 角色預覽模型來源。
     * @property character 模型所屬的外觀。
     */
    private data class CharacterModelGuard(
        private val previews: ClientAiCharacterPreviews,
        private val character: AiCharacterSnapshot,
    ) : GuideSceneRenderGuard {
        override fun run(draw: () -> Unit) {
            previews.guardSceneModel(character, draw)
        }
    }

    /**
     * 決定牌桌擺法的條件。牌面、規則模組與事件頁以同一個物件比對，不逐項比較內容，每一幀查詢時不必走過整份牌面。
     *
     * @property state 牌面。
     * @property module 規則模組。
     * @property handsOpen 手牌是否面朝上攤開。
     * @property eventPages 已讀到的事件頁，決定哪些贏家攤牌。不在回放時為 null。
     */
    private class ArrangementKey(
        val state: HistoryRoundStateDto,
        val module: MahjongRuleModule<*>,
        val handsOpen: Boolean,
        val eventPages: List<HistoryRoundEventsDto>?,
    ) {
        /**
         * 是否為同樣的擺法條件。
         *
         * @param other 比較對象。
         * @return 牌面、規則模組與事件頁都是同一個物件，手牌選擇也相同時為 true。
         */
        override fun equals(other: Any?): Boolean = other is ArrangementKey &&
            other.state === state &&
            other.module === module &&
            other.handsOpen == handsOpen &&
            other.eventPages === eventPages

        /**
         * 依物件身分計算的雜湊值。
         *
         * @return 雜湊值。
         */
        override fun hashCode(): Int = Objects.hash(System.identityHashCode(state), System.identityHashCode(module), handsOpen, System.identityHashCode(eventPages))
    }

    /** 場景的尺寸與時間換算。 */
    private companion object {
        /** 還不知道玩家名稱時，模型 profile 使用的名稱。名牌不會畫出，只用來建立模型。 */
        const val UNKNOWN_PROFILE_NAME = "player"

        /** 一秒的遊戲 tick 數，動畫依此換算時間。 */
        const val TICKS_PER_SECOND = 20.0

        /** 留著的擺好牌桌份數：動畫前後兩步。 */
        const val ARRANGEMENT_CACHE_SIZE = 2

        /** 半圈的角度。 */
        const val HALF_TURN = 180f

        /** 桌子中心的水平座標，controller 位於原點方塊。 */
        const val TABLE_CENTER = 0.5
    }
}
