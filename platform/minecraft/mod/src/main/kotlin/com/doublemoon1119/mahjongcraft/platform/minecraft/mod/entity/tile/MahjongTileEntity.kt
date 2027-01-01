package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.TablePresentationBusyPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.AnimatedMahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.GameManagedEntityNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MotionSlideText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.NonBlockingPresentationLeaseCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedMotionAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyContribution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusySources
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data.MahjongTileItemStackData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.EntityMahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readFloat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readLong
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.nextTileAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.normalizedTileAssetKey
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityDimensions
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 可自由放置的麻將牌 entity。
 *
 * 正式牌局接線後，權威 [IdentifiedTile] 的 ID 會直接使用此 entity 的 UUID，
 * 不在 entity 內複製麻將規則狀態。牌局管理中的 entity 由 [managedByGame]／[managedTableId] 區分自由放置模式，
 * 比照 [MahjongDiceEntity] 的雙態設計。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongTileEntity(
    type: EntityType<out MahjongTileEntity>,
    world: Level,
) : AnimatedMahjongEntity<MahjongTilePose>(type, world),
    RecheckedManagedEntity,
    TableBusySource {
    /** 僅供本地 client 同種牌提示使用的原版 outline RGB。不追蹤也不持久化。 */
    private var matchingHighlightColor: Int? = null

    /** 僅供本地 client 動作選牌（例如多選 rule decision）使用的原版 outline RGB。不追蹤也不持久化。 */
    private var selectionHighlightColor: Int? = null

    /** 僅供本地 client 最新捨牌標示使用的原版 outline RGB。不追蹤也不持久化。 */
    private var latestDiscardHighlightColor: Int? = null

    /** 原版或其他來源未啟用 glowing 時，加入本地選牌提示、同種牌提示或最新捨牌標示狀態。 */
    override fun isCurrentlyGlowing(): Boolean = super<AnimatedMahjongEntity>.isCurrentlyGlowing() ||
        selectionHighlightColor != null ||
        matchingHighlightColor != null ||
        latestDiscardHighlightColor != null

    /**
     * 原版 glowing 優先。其次是選牌提示（比同種牌提示更即時可動作），再來是同種牌提示，最後才是一直亮著的最新捨牌標示。
     */
    override fun getTeamColor(): Int = if (super<AnimatedMahjongEntity>.isCurrentlyGlowing()) {
        super<AnimatedMahjongEntity>.getTeamColor()
    } else {
        selectionHighlightColor ?: matchingHighlightColor ?: latestDiscardHighlightColor ?: super<AnimatedMahjongEntity>.getTeamColor()
    }

    /** 設定僅供目前 client 使用的同種牌描邊色彩。 */
    fun setMatchingHighlight(rgb: Int) {
        matchingHighlightColor = rgb and 0xFFFFFF
    }

    /** 清除本地同種牌描邊，不影響原版或其他模組的 glowing flag。 */
    fun clearMatchingHighlight() {
        matchingHighlightColor = null
    }

    /** 設定僅供目前 client 使用的動作選牌描邊色彩（例如多選 rule decision 中已選取的牌）。 */
    fun setSelectionHighlight(rgb: Int) {
        selectionHighlightColor = rgb and 0xFFFFFF
    }

    /** 清除本地選牌描邊，不影響原版或其他模組的 glowing flag。 */
    fun clearSelectionHighlight() {
        selectionHighlightColor = null
    }

    /** 設定僅供目前 client 使用的最新捨牌描邊色彩。 */
    fun setLatestDiscardHighlight(rgb: Int) {
        latestDiscardHighlightColor = rgb and 0xFFFFFF
    }

    /** 清除本地最新捨牌描邊，不影響原版或其他模組的 glowing flag。 */
    fun clearLatestDiscardHighlight() {
        latestDiscardHighlightColor = null
    }

    /**
     * 牌面素材 key。外部輸入會正規化為支援值或 `unknown`。
     *
     * 牌局管理中的 entity（[managedByGame] 為 `true`）恆定為 [UNKNOWN_TILE_ASSET_KEY]，不寫入真正
     * 牌面——tracked data 會廣播給所有 tracking 到這個 entity 的 client，沒辦法只給特定玩家看到真牌
     * 面，真正牌面完全交給 client 端依 `TableStateSnapshot` 的可見性規則另外呈現。
     */
    var tileAssetKey: String
        get() = entityData[TILE_ASSET_KEY].normalizedTileAssetKey(GlobalContext.get().get<MinecraftTileAssetRegistry>())
        set(value) {
            val normalized = if (managedByGame) UNKNOWN_TILE_ASSET_KEY else value.normalizedTileAssetKey(GlobalContext.get().get<MinecraftTileAssetRegistry>())
            entityData.set(TILE_ASSET_KEY, normalized)
        }

    /**
     * 牌相對標準大小（[MahjongTileSize.BASE]）的縮放倍率，由所屬牌桌規則的桌面牌位配置決定。自由放置的牌為 `1.0`。
     * 改變後立即更新 bounding box，模型也以同一個倍率繪製。
     */
    val tileScale: Double
        get() = entityData[TILE_SCALE].toDouble()

    /** 這張牌的大小，由 [tileScale] 換算。 */
    val tileSize: MahjongTileSize
        get() = MahjongTileSize.BASE.scaled(tileScale)

    /** 牌相對於表面的姿態。改變後立即更新 bounding box。 */
    var tilePose: MahjongTilePose
        get() = MahjongTilePose.fromNameOrDefault(entityData[TILE_POSE])
        set(value) = entityData.set(TILE_POSE, value.name)

    /** 伺服器目前佇列最後排定的姿態。沒有排定姿態時使用當前姿態。 */
    val queuedTilePose: MahjongTilePose
        get() {
            check(!level().isClientSide) { "Queued tile pose is only available on the server" }
            return finalQueuedCustomState(tilePose)
        }

    /** 是否阻擋玩家及其他非麻將牌 entity。由目前 server config 同步，不寫入世界存檔。 */
    var physicalCollisionEnabled: Boolean
        get() = entityData[PHYSICAL_COLLISION_ENABLED]
        set(value) = entityData.set(PHYSICAL_COLLISION_ENABLED, value)

    /** 是否由正式牌局管理。管理中的牌不接受自由放置互動。 */
    var managedByGame: Boolean
        get() = entityData[MANAGED_BY_GAME]
        set(value) = entityData.set(MANAGED_BY_GAME, value)

    /** 每個 tick 都會讀的同步桌號，只在同步字串改變時重新解析。 */
    private val parsedTableId = SyncedUuidCache()

    /** 每個 tick 都會讀的同步場次，只在同步字串改變時重新解析。 */
    private val parsedMatchId = SyncedUuidCache()

    /** 同步的邏輯牌識別碼，只在同步字串改變時重新解析。 */
    private val parsedLogicalTileId = SyncedUuidCache()

    /** 正式牌局所屬麻將桌。自由放置牌為 null。 */
    override var managedTableId: Uuid?
        get() = parsedTableId.of(entityData[MANAGED_TABLE_ID])
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /** 正式牌局所屬場次。自由放置牌為 null。同步給客戶端，讓舊場的牌不會被對應到新場的牌面與操作。 */
    var managedMatchId: Uuid?
        get() = parsedMatchId.of(entityData[MANAGED_MATCH_ID])
        private set(value) = entityData.set(MANAGED_MATCH_ID, value?.toString().orEmpty())

    /**
     * 正式牌局中這張牌的邏輯牌識別碼，與權威狀態裡的牌對應。實體 UUID 由場次與它導出，見 [ManagedTileEntityIds]。
     * 自由放置牌為 null。同步給客戶端，客戶端以它加 [managedMatchId] 對應快照。
     */
    var logicalTileId: Uuid?
        get() = parsedLogicalTileId.of(entityData[MANAGED_TILE_ID])
        private set(value) = entityData.set(MANAGED_TILE_ID, value?.toString().orEmpty())

    /**
     * 這張牌在 [snapshotMatchId] 那一場快照中的牌識別碼。
     *
     * @param snapshotMatchId 快照所屬的場次。沒有對局時為 null。
     * @return 邏輯牌識別碼。牌不受管理、不屬於那一場或沒有快照場次時為 null。
     */
    fun snapshotTileId(snapshotMatchId: Uuid?): Uuid? = logicalTileId?.takeIf { snapshotMatchId != null && managedMatchId == snapshotMatchId }

    /** 最近一次捨牌或鳴牌落地後的短暫提示種類。 */
    val actionPopupKind: TileActionPopupKind get() = TileActionPopupKind.fromNameOrDefault(entityData[ACTION_POPUP_KIND])

    /** 短暫牌面提示開始淡入的絕對時間。 */
    val actionPopupStartGameTime: Long get() = entityData[ACTION_POPUP_START_GAME_TIME]

    /** 短暫牌面提示完成淡出的絕對時間。 */
    val actionPopupEndGameTime: Long get() = entityData[ACTION_POPUP_END_GAME_TIME]

    /**
     * 短暫牌面提示這一刻的不透明度，包含淡入與淡出。
     *
     * @param partialTick 部分 tick 進度。
     * @return 不在顯示期間時為 0。
     */
    fun actionPopupOpacity(partialTick: Float): Float {
        val now = level().gameTime.toDouble() + partialTick
        val elapsed = now - actionPopupStartGameTime
        val remaining = actionPopupEndGameTime - now
        return (minOf(elapsed, remaining) / ACTION_POPUP_FADE_TICKS).coerceIn(0.0, 1.0).toFloat()
    }

    /** 由單一錨點承載的完整副露提示排列。非副露錨點為空集合。 */
    val meldActionPopupTiles: List<MeldActionPopupTile>
        get() = entityData[MELD_ACTION_POPUP_TILES].split(";").mapNotNull { encoded ->
            val parts = encoded.split(",")
            val tileId = parts.getOrNull(0)?.let { parseCanonicalUuidOrNull(it) } ?: return@mapNotNull null
            MeldActionPopupTile(tileId, claimed = parts.getOrNull(1) == "1")
        }

    /**
     * 在 server 端設定一次可持久化的落地牌面提示時間線。
     *
     * @param kind 要顯示的提示種類，不可為 `NONE`。
     * @param startGameTime 提示開始的絕對遊戲時間。
     * @param endGameTime 提示結束的絕對遊戲時間，必須晚於開始時間。
     */
    fun showActionPopup(kind: TileActionPopupKind, startGameTime: Long, endGameTime: Long) {
        check(!level().isClientSide) { "Tile action popup is server-only" }
        require(kind != TileActionPopupKind.NONE) { "Tile action popup kind must be visible" }
        require(endGameTime > startGameTime) { "Tile action popup must have a positive duration" }
        entityData.set(ACTION_POPUP_KIND, kind.name)
        entityData.set(ACTION_POPUP_START_GAME_TIME, startGameTime)
        entityData.set(ACTION_POPUP_END_GAME_TIME, endGameTime)
    }

    /**
     * 在一張錨點牌上保存整組副露的顯示順序、哪一張是鳴取牌，以及顯示時間線。
     *
     * @param tiles 依顯示順序排列的牌與鳴取標記，不可為空。
     * @param startGameTime 提示開始的絕對遊戲時間。
     * @param endGameTime 提示結束的絕對遊戲時間。
     */
    fun showMeldActionPopup(tiles: List<MeldActionPopupTile>, startGameTime: Long, endGameTime: Long) {
        require(tiles.isNotEmpty()) { "Meld action popup must contain tiles" }
        showActionPopup(TileActionPopupKind.MELD, startGameTime, endGameTime)
        entityData.set(
            MELD_ACTION_POPUP_TILES,
            tiles.joinToString(";") { tile ->
                "${tile.tileId},${if (tile.claimed) 1 else 0}"
            },
        )
    }

    /**
     * 這張牌的動畫**不**列入整桌忙碌判定的絕對到期時間。`0` 代表沒有這種豁免（一般情況）。
     *
     * - 中途胡牌（本局在胡牌後仍繼續）會在已完成玩家的真實牌上排入理牌、倒牌、隱形、恢復顯示與蓋牌動畫。
     *   這些動畫不阻擋其他仍在本局中的玩家繼續摸打。
     * - [TablePresentationBusyTracker] 的整桌忙碌判定會掃描這桌有沒有任何牌正在動畫，因此這些牌需要這個豁免。
     * - 使用到期時間而不是布林旗標。它與牌桌呈現時間軸、動畫佇列一樣是絕對 game time，寫進 entity NBT 後跨重啟語意不變，
     *   時間到了自然失效，不需要事後清除。
     */
    var nonBlockingPresentationUntilGameTime: Long = 0L
        private set

    /**
     * 只在 server 端建立可持久化的「動畫不阻塞全桌」lease。重複呼叫只允許延長。
     *
     * 呼叫端負責涵蓋整段不擋遊戲流程的動畫，例如中途胡牌演出（含收尾的蓋牌動畫）或同時播放的步驟，見
     * `ServerThreadGamePresentationPublisher`。
     *
     * @param endGameTime 不阻塞整桌忙碌判定的 lease 到期時間。
     */
    fun exemptFromTableBusyUntil(endGameTime: Long) {
        check(!level().isClientSide) { "Non-blocking presentation lease is server-only" }
        if (endGameTime <= nonBlockingPresentationUntilGameTime) return
        nonBlockingPresentationUntilGameTime = endGameTime
        TableBusySources.refresh(this)
    }

    override val busyTableId: Uuid?
        get() = managedTableId

    /** 佇列還有步驟時讓所屬牌桌整桌忙碌，從 [TablePresentationBusyPolicy.blockingFromGameTime] 開始算。 */
    override fun busyContributions(dimensionId: String): List<TableBusyContribution> = if (isAnimating) {
        listOf(
            element = TableBusyContribution(
                kind = TableBusyKind.WHOLE_TABLE,
                dimensionId = dimensionId,
                from = TablePresentationBusyPolicy.blockingFromGameTime(nonBlockingPresentationUntilGameTime),
            ),
        )
    } else {
        emptyList()
    }

    override fun onAnimationQueueChanged() = TableBusySources.refresh(this)

    /**
     * 這張牌目前的動畫是否應該讓整桌進入忙碌狀態。判斷規則本身見 [TablePresentationBusyPolicy]。
     *
     * @param currentGameTime 目前的絕對 server game time。
     */
    fun blocksTableBusy(currentGameTime: Long): Boolean = TablePresentationBusyPolicy.tileBlocksTableBusy(
        isAnimating = isAnimating,
        nonBlockingUntilGameTime = nonBlockingPresentationUntilGameTime,
        currentGameTime = currentGameTime,
    )

    /**
     * 是否正在播放由伺服器啟動的運動動畫（牌牆生成掉落、發牌、摸牌、丟牌共用同一套機制，見
     * [applyPlayMotion]）。`entity` 本身固定 `moveTo` 到動畫**終點**，動畫期間
     * 的視覺位移／姿態旋轉完全由 client 端 renderer 依 [animationStartGameTime] 等欄位即時計算插值，
     * 不影響這個欄位代表的實際邏輯位置——比照 [MahjongDiceEntity.rolling] 的既有設計。
     */
    var animating: Boolean
        get() = MOTION.isAnimating(entityData)
        private set(value) = MOTION.setAnimating(entityData, value)

    /** 動畫開始時的 server game time。 */
    val animationStartGameTime: Long
        get() = MOTION.startGameTime(entityData)

    /** 動畫總長度，以 server ticks 表示。 */
    val animationDurationTicks: Int
        get() = MOTION.durationTicks(entityData)

    /** 拋物線最高額外高度。`0` 代表純直落，不套用拋物線。 */
    val animationArcHeight: Double
        get() = MOTION.arcHeight(entityData)

    /** 動畫起點相對 entity 最終位置的向量。 */
    val animationStartOffset: DiceAnimationVector
        get() = MOTION.startOffset(entityData)

    /** 動畫起點相對 entity 真實終點 yaw 的角差。 */
    val animationStartYawOffsetDegrees: Float
        get() = entityData[ANIMATION_START_YAW_OFFSET]

    /** 動畫起始姿態的局部 X 軸旋轉角。 */
    val animationStartPoseRotationDegrees: Float
        get() = entityData[ANIMATION_START_POSE_ROTATION]

    /** 動畫結束姿態的局部 X 軸旋轉角。 */
    val animationEndPoseRotationDegrees: Float
        get() = entityData[ANIMATION_END_POSE_ROTATION]

    /** 姿態旋轉角是否也套用 ease-out 曲線，理由見 [AnimationStep.PlayMotion.easeRotation] KDoc。 */
    val animationEaseRotation: Boolean
        get() = entityData[ANIMATION_EASE_ROTATION]

    /** 動畫是否走「提起、橫移、放下」的路線，見 [AnimationStep.PlayMotion.liftCarryLower]。 */
    val animationLiftCarryLower: Boolean
        get() = entityData[ANIMATION_LIFT_CARRY_LOWER]

    /** 動畫途中往前進方向傾斜的角度，見 [AnimationStep.PlayMotion.leanDegrees]。 */
    val animationLeanDegrees: Float
        get() = entityData[ANIMATION_LEAN]

    /** 動畫平移的路線，見 [AnimationStep.PlayMotion.slide]。不是平移時為 null。 */
    val animationSlide: MotionSlide?
        get() = MotionSlideText.read(entityData[ANIMATION_SLIDE])

    init {
        setNoGravity(true)
    }

    /** 依 [AnimationStep.PlayMotion] 同步既有的 render 用 tracked data 欄位。 */
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) {
        MOTION.start(entityData, step, startGameTime)
        entityData.set(ANIMATION_START_POSE_ROTATION, step.startPoseRotationDegrees)
        entityData.set(ANIMATION_END_POSE_ROTATION, step.endPoseRotationDegrees)
        entityData.set(ANIMATION_EASE_ROTATION, step.easeRotation)
        entityData.set(ANIMATION_START_YAW_OFFSET, step.startYawOffsetDegrees)
        entityData.set(ANIMATION_LIFT_CARRY_LOWER, step.liftCarryLower)
        entityData.set(ANIMATION_LEAN, step.leanDegrees)
        entityData.set(ANIMATION_SLIDE, MotionSlideText.write(step.slide))
        animating = true
    }

    /** 動畫播完，render 端不再需要內插，實際邏輯位置早已是 [applyPlayMotion] 呼叫前設定好的終點。 */
    override fun onPlayMotionCompleted() {
        animating = false
    }

    /** [AnimationStep.Custom] 攜帶的姿態切換，瞬間套用。 */
    override fun applyCustomStep(step: MahjongTilePose) {
        tilePose = step
    }

    /** 序列化姿態名稱。持久化仍使用名稱以避免 enum 重排影響存檔，理由同 [writeSavedData]。 */
    override fun serializeCustomStep(step: MahjongTilePose, nbt: CompoundTag) {
        nbt.putString(NBT_KEY_POSE, step.name)
    }

    /** 還原姿態名稱，非法值使用安全預設。 */
    override fun deserializeCustomStep(nbt: CompoundTag): MahjongTilePose = MahjongTilePose.fromNameOrDefault(nbt.readString(NBT_KEY_POSE))

    /**
     * 將牌標記為指定正式牌局桌子與場次管理。[tileAssetKey] 的 setter 會因此自動鎖定為 [UNKNOWN_TILE_ASSET_KEY]。
     *
     * 實體 UUID 必須是由 [matchId] 與 [tileId] 導出的那一個，見 [ManagedTileEntityIds.entityId]。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     * @param tileId 邏輯牌識別碼。
     * @param tileScale 所屬牌桌規則的牌縮放倍率，見 [TableTileLayoutProfile.tileScale]。
     */
    fun assignToTable(tableId: Uuid, matchId: Uuid, tileId: Uuid, tileScale: Double) {
        check(!level().isClientSide) { "Managed tiles must be assigned by the server" }
        require(tileScale.isValidTileScale()) { "Tile scale $tileScale is outside the supported range" }
        check(uuid == ManagedTileEntityIds.entityId(matchId, tileId).toJavaUuid()) { "A managed tile must use the entity id derived from its match and tile" }
        managedByGame = true
        managedTableId = tableId
        managedMatchId = matchId
        logicalTileId = tileId
        entityData.set(TILE_SCALE, tileScale.toFloat())
        TableBusySources.refresh(this)
    }

    /**
     * 管理中的牌以所屬場次判斷擁有者，見 [ManagedEntityOwnership]；自由放置的牌不受管理。
     *
     * - 只比對場次，不比對這張牌是否還在牌牆、手牌、牌河或副露。同一場內換局時，由每局重建時整批清空重新生成的機制
     *   換掉舊局的牌，見 [EntityMahjongTileWallPresenter.present] KDoc。
     * - 判斷只讀已發布的權威狀態，不等鎖。
     */
    override fun managedOwnership(level: ServerLevel): ManagedOwnership? = when {
        !managedByGame -> null
        logicalTileId == null -> ManagedOwnership.GONE
        else -> ManagedEntityOwnership.ofMatch(level, managedTableId, managedMatchId)
    }

    /** 依 server policy 決定是否提供物理阻擋。展示交接後的隱形牌不得繼續形成看不見的牆。 */
    override fun canBeCollidedWith(): Boolean = !isInvisible && physicalCollisionEnabled

    /** 麻將牌彼此永遠不產生物理碰撞，其他 entity 則依目前 server policy 與原版規則處理。 */
    override fun canCollideWith(other: Entity): Boolean = !isInvisible &&
        physicalCollisionEnabled &&
        other !is MahjongTileEntity &&
        super.canCollideWith(other)

    /** 麻將牌固定不動，不參與一般 entity 推擠。 */
    override fun isPushable(): Boolean = false

    /** 允許玩家視線 raycast 選取麻將牌，以執行右鍵互動與後續 HUD targeting。 */
    override fun isPickable(): Boolean = !isInvisible && !isRemoved

    /** 允許麻將牌成為攻擊目標。與控制視線選取的 [isPickable] 分開處理。 */
    override fun isAttackable(): Boolean = !isRemoved

    /**
     * 判斷是否在畫面內的範圍。實體固定在動畫終點，移動途中的牌畫在別處，因此範圍涵蓋起點、途中的轉折點與終點。
     */
    override fun getBoundingBoxForCulling(): AABB {
        val box = super.getBoundingBoxForCulling()
        if (!animating) return box
        val start = animationStartOffset
        return animationSlide?.corners.orEmpty().fold(box.minmax(box.move(start.x, start.y, start.z))) { covered, corner ->
            covered.minmax(box.move(corner.offsetX, start.y, corner.offsetZ))
        }
    }

    /** 依直立或平放姿態與 [tileSize] 提供實際尺寸。 */
    override fun getDimensions(pose: Pose): EntityDimensions {
        val size = tileSize
        return when (tilePose) {
            MahjongTilePose.STANDING -> EntityDimensions.fixed(size.width.toFloat(), size.height.toFloat())
            MahjongTilePose.FACE_UP, MahjongTilePose.FACE_DOWN -> EntityDimensions.fixed(size.height.toFloat(), size.depth.toFloat())
        }
    }

    /**
     * 姿態或縮放倍率同步後立即重算 bounding box，並保留切換前的底面高度。
     *
     * [refreshDimensions] 在 entity 由直立縮成平放尺寸時可能調整位置。重新以原本底面定位可避免模型與
     * bounding box 一起浮離所放置的表面。Server 本地更新與 client tracked data 同步都經過此入口。
     */
    override fun onSyncedDataUpdated(data: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(data)
        if (data == TILE_POSE || data == TILE_SCALE) {
            val bottomY = boundingBox.minY
            refreshDimensions()
            setPos(x, bottomY, z)
        }
    }

    /**
     * 普通右鍵循環牌面。蹲下右鍵循環姿態。牌局管理中的牌改右鍵直接捨牌（見 [interactManaged]），
     * 不區分蹲下——立直宣告改由 GUI／HUD 詢問玩家，不使用蹲下右鍵麻將牌。
     *
     * @param player 互動的玩家。
     * @param hand 使用的手。此 entity 的互動不區分主手與副手。
     */
    override fun interact(player: Player, hand: InteractionHand): InteractionResult {
        if (managedByGame) return interactManaged(player)
        if (level().isClientSide) return InteractionResult.SUCCESS

        if (player.isShiftKeyDown) {
            tilePose = tilePose.next()
        } else {
            tileAssetKey = tileAssetKey.nextTileAssetKey(GlobalContext.get().get<MinecraftTileAssetRegistry>())
        }
        return InteractionResult.CONSUME
    }

    /**
     * 牌局管理中的牌右鍵。
     *
     * - 客戶端：操作介面沒有先處理的點擊（例如自己回合直接點手牌捨牌）交給 [ManagedTileClientClicks]，送出帶著決策鍵的點牌封包；
     *   伺服器依封包核對牌與決策，見 `MahjongTableGameActionService.clickManagedTile`。
     * - 伺服器：原版的實體互動封包不派送、不回饋，只回傳已處理。各載入器可能另外送出原版互動封包，因此不能在這裡捨牌。
     *
     * @param player 嘗試操作這張受牌局管理麻將牌的玩家。
     */
    private fun interactManaged(player: Player): InteractionResult {
        if (!level().isClientSide) return InteractionResult.CONSUME
        if (player.isLocalPlayer) ManagedTileClientClicks.handler?.invoke(this)
        return InteractionResult.SUCCESS
    }

    /**
     * 玩家左鍵攻擊時回收牌張。生存模式掉落保留牌面的物品，創造模式只移除 entity。牌局管理中的牌不能被回收。
     *
     * @param attacker 攻擊此牌的 entity。只有玩家能回收自由放置的牌。
     */
    override fun skipAttackInteraction(attacker: Entity): Boolean {
        if (managedByGame) return false
        val player = attacker as? Player ?: return false
        if (!level().isClientSide) {
            if (!player.abilities.instabuild) {
                spawnAtLocation(asItemStack())
            }
            playSound(SoundEvents.ITEM_FRAME_BREAK, 1.0f, 1.0f)
            discard()
        }
        return true
    }

    /** 建立保留目前牌面 asset key 的麻將牌物品。 */
    private fun asItemStack(): ItemStack = ItemStack(ModItems.MAHJONG_TILE).also {
        MahjongTileItemStackData.write(it, tileAssetKey)
    }

    /** 創造模式中鍵複製自由牌。牌局管理中的牌不公開其隱藏牌面。 */
    override fun getPickResult(): ItemStack? = if (managedByGame) null else asItemStack()

    /** 初始化 client/server 同步的牌面、姿態與管理狀態。 */
    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(TILE_ASSET_KEY, UNKNOWN_TILE_ASSET_KEY)
        data.define(TILE_POSE, MahjongTilePose.STANDING.name)
        data.define(TILE_SCALE, 1.0f)
        data.define(PHYSICAL_COLLISION_ENABLED, true)
        data.define(MANAGED_BY_GAME, false)
        data.define(MANAGED_TABLE_ID, "")
        data.define(MANAGED_MATCH_ID, "")
        data.define(MANAGED_TILE_ID, "")
        MOTION.define(data)
        data.define(ANIMATION_START_POSE_ROTATION, 0.0f)
        data.define(ANIMATION_END_POSE_ROTATION, 0.0f)
        data.define(ANIMATION_EASE_ROTATION, false)
        data.define(ANIMATION_START_YAW_OFFSET, 0.0f)
        data.define(ANIMATION_LIFT_CARRY_LOWER, false)
        data.define(ANIMATION_LEAN, 0.0f)
        data.define(ANIMATION_SLIDE, "")
        data.define(ACTION_POPUP_KIND, TileActionPopupKind.NONE.name)
        data.define(ACTION_POPUP_START_GAME_TIME, 0L)
        data.define(ACTION_POPUP_END_GAME_TIME, 0L)
        data.define(MELD_ACTION_POPUP_TILES, "")
    }

    /**
     * 從世界存檔還原牌面、姿態、管理狀態與動畫佇列，非法值使用安全預設。動畫佇列一併還原
     * （[readAnimationQueueFromNbt]），動畫播放中離開世界時牌才不會卡在半空——佇列裡
     * 還沒播完的 step 會在世界重新載入、entity 開始被 tick 之後自動接續播放，不需要另外觸發。
     */
    override fun readSavedData(nbt: CompoundTag) {
        val management = GameManagedEntityNbt.read(nbt)
        managedByGame = management.managedByGame
        managedTableId = management.tableId
        managedMatchId = management.matchId
        logicalTileId = nbt.readString(NBT_KEY_LOGICAL_TILE_ID).takeIf(String::isNotBlank)?.let(::parseCanonicalUuidOrNull)
        entityData.set(TILE_SCALE, nbt.readFloat(NBT_KEY_TILE_SCALE).takeIf { it.toDouble().isValidTileScale() } ?: 1.0f)
        tileAssetKey = nbt.readString(NBT_KEY_TILE)
        tilePose = MahjongTilePose.fromNameOrDefault(nbt.readString(NBT_KEY_POSE))
        entityData.set(ACTION_POPUP_KIND, TileActionPopupKindNbt.read(nbt, NBT_KEY_ACTION_POPUP_KIND).name)
        entityData.set(ACTION_POPUP_START_GAME_TIME, nbt.readLong(NBT_KEY_ACTION_POPUP_START_GAME_TIME))
        entityData.set(ACTION_POPUP_END_GAME_TIME, nbt.readLong(NBT_KEY_ACTION_POPUP_END_GAME_TIME))
        entityData.set(MELD_ACTION_POPUP_TILES, nbt.readString(NBT_KEY_MELD_ACTION_POPUP_TILES))
        nonBlockingPresentationUntilGameTime = NonBlockingPresentationLeaseCodec.read(nbt)
        readAnimationQueueFromNbt(nbt)
        TableBusySources.refresh(this)
    }

    /** 將牌面、姿態、管理狀態與動畫佇列寫入世界存檔，理由同 [readSavedData]。 */
    override fun writeSavedData(nbt: CompoundTag) {
        nbt.putString(NBT_KEY_TILE, tileAssetKey)
        nbt.putString(NBT_KEY_POSE, tilePose.name)
        GameManagedEntityNbt.write(nbt, managedByGame, managedTableId, managedMatchId)
        logicalTileId?.let { nbt.putString(NBT_KEY_LOGICAL_TILE_ID, it.toString()) }
        nbt.putFloat(NBT_KEY_TILE_SCALE, entityData[TILE_SCALE])
        TileActionPopupKindNbt.write(nbt, NBT_KEY_ACTION_POPUP_KIND, actionPopupKind)
        nbt.putLong(NBT_KEY_ACTION_POPUP_START_GAME_TIME, actionPopupStartGameTime)
        nbt.putLong(NBT_KEY_ACTION_POPUP_END_GAME_TIME, actionPopupEndGameTime)
        nbt.putString(NBT_KEY_MELD_ACTION_POPUP_TILES, entityData[MELD_ACTION_POPUP_TILES])
        NonBlockingPresentationLeaseCodec.write(nbt, nonBlockingPresentationUntilGameTime)
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 短暫牌面提示淡入及淡出的 tick 數。 */
        private const val ACTION_POPUP_FADE_TICKS = 4.0

        /** 標準大小的麻將牌世界寬度，牌模型以這個大小建立。實際大小見 [tileSize]。 */
        val TILE_WIDTH = MahjongTileSize.BASE.width.toFloat()

        /** 標準大小的麻將牌世界高度。 */
        val TILE_HEIGHT = MahjongTileSize.BASE.height.toFloat()

        /** 標準大小的麻將牌世界深度。 */
        val TILE_DEPTH = MahjongTileSize.BASE.depth.toFloat()

        /** 牌面世界存檔 key。 */
        private const val NBT_KEY_TILE = "Tile"

        /** 姿態世界存檔 key。 */
        private const val NBT_KEY_POSE = "Pose"

        /** 牌縮放倍率的世界存檔 key。 */
        private const val NBT_KEY_TILE_SCALE = "TileScale"

        /** 邏輯牌識別碼的保存鍵。 */
        private const val NBT_KEY_LOGICAL_TILE_ID = "LogicalTileId"

        /** 捨牌或鳴牌提示種類的世界存檔 key。 */
        private const val NBT_KEY_ACTION_POPUP_KIND = "ActionPopupKind"

        /** 捨牌或鳴牌提示淡入開始時間的世界存檔 key。 */
        private const val NBT_KEY_ACTION_POPUP_START_GAME_TIME = "ActionPopupStartGameTime"

        /** 捨牌或鳴牌提示淡出完成時間的世界存檔 key。 */
        private const val NBT_KEY_ACTION_POPUP_END_GAME_TIME = "ActionPopupEndGameTime"

        /** 副露提示排列的世界存檔 key。 */
        private const val NBT_KEY_MELD_ACTION_POPUP_TILES = "MeldActionPopupTiles"

        /** 同步牌面素材 key。 */
        private val TILE_ASSET_KEY: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步最近一次捨牌或鳴牌的提示種類。 */
        private val ACTION_POPUP_KIND: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步提示淡入開始的絕對遊戲時間。 */
        private val ACTION_POPUP_START_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.LONG)

        /** 同步提示淡出完成的絕對遊戲時間。 */
        private val ACTION_POPUP_END_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.LONG)

        /** 同步完整副露提示排列。 */
        private val MELD_ACTION_POPUP_TILES: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步牌的縮放倍率，見 [tileScale]。 */
        private val TILE_SCALE: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 以名稱同步姿態。宣告順序不影響同步語意。 */
        private val TILE_POSE: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步目前 server policy 決定的物理碰撞開關。 */
        private val PHYSICAL_COLLISION_ENABLED: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步是否由正式牌局管理。 */
        private val MANAGED_BY_GAME: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步正式牌局所屬麻將桌 UUID。空字串表示自由放置。 */
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步正式牌局所屬場次 UUID。空字串表示自由放置。 */
        private val MANAGED_MATCH_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步正式牌局的邏輯牌識別碼。空字串表示自由放置。 */
        private val MANAGED_TILE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)

        /** 伺服器啟動的移動動畫的同步欄位。 */
        private val MOTION = SyncedMotionAnimation(MahjongTileEntity::class.java)

        /** 同步動畫起始姿態的局部 X 軸旋轉角。 */
        private val ANIMATION_START_POSE_ROTATION: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫結束姿態的局部 X 軸旋轉角。 */
        private val ANIMATION_END_POSE_ROTATION: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步姿態旋轉角是否也套用 ease-out 曲線。 */
        private val ANIMATION_EASE_ROTATION: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步動畫起點相對真實終點 yaw 的角差。 */
        private val ANIMATION_START_YAW_OFFSET: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫是否走「提起、橫移、放下」的路線。 */
        private val ANIMATION_LIFT_CARRY_LOWER: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步動畫途中往前進方向傾斜的角度。 */
        private val ANIMATION_LEAN: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 動畫平移的路線，格式見 [MotionSlideText]。 */
        private val ANIMATION_SLIDE: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.STRING)
    }
}

/** 同步字串形式的 UUID，只在字串改變時重新解析。空字串或格式錯誤時為 null。 */
internal class SyncedUuidCache {
    /** 上次解析的同步字串。 */
    private var encoded: String? = null

    /** 上次解析的結果。 */
    private var value: Uuid? = null

    /**
     * 取得 [current] 對應的 UUID。
     *
     * @param current 目前的同步字串。
     * @return 解析結果。
     */
    fun of(current: String): Uuid? {
        if (current != encoded) {
            encoded = current
            value = current.takeIf(String::isNotBlank)?.let(::parseCanonicalUuidOrNull)
        }
        return value
    }
}
