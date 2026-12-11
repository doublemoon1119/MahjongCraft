@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.TablePresentationBusyPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongTileItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableBusyContribution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableBusyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableBusySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableBusySourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.MahjongTableGameActionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.EntityMahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.nextTileAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.normalizedTileAssetKey
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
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
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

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
    type: EntityType<out MahjongTileEntity> = ModEntities.mahjongTile,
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
     * 呼叫端負責涵蓋整段中途胡牌演出（含收尾的蓋牌動畫），見
     * `ServerThreadGamePresentationPublisher.publishWinPresentation`。
     *
     * @param endGameTime 不阻塞整桌忙碌判定的 lease 到期時間。
     */
    fun exemptFromTableBusyUntil(endGameTime: Long) {
        check(!level().isClientSide) { "Non-blocking presentation lease is server-only" }
        if (endGameTime <= nonBlockingPresentationUntilGameTime) return
        nonBlockingPresentationUntilGameTime = endGameTime
        TableBusySourceEvents.refresh(this)
    }

    override val busyTableId: Uuid?
        get() = managedTableId

    /** 佇列還有步驟時讓所屬牌桌整桌忙碌，從不阻塞期限 [nonBlockingPresentationUntilGameTime] 開始算。 */
    override fun busyContributions(dimensionId: String): List<TableBusyContribution> = if (isAnimating) {
        listOf(TableBusyContribution(TableBusyKind.WHOLE_TABLE, dimensionId, from = nonBlockingPresentationUntilGameTime))
    } else {
        emptyList()
    }

    override fun onAnimationQueueChanged() = TableBusySourceEvents.refresh(this)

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
        get() = entityData[ANIMATING]
        private set(value) = entityData.set(ANIMATING, value)

    /** 動畫開始時的 server game time。 */
    val animationStartGameTime: Long
        get() = entityData[ANIMATION_START_GAME_TIME]

    /** 動畫總長度，以 server ticks 表示。 */
    val animationDurationTicks: Int
        get() = entityData[ANIMATION_DURATION_TICKS]

    /** 拋物線最高額外高度。`0` 代表純直落，不套用拋物線。 */
    val animationArcHeight: Double
        get() = entityData[ANIMATION_ARC_HEIGHT].toDouble()

    /** 動畫起點相對 entity 最終位置的向量。 */
    val animationStartOffset: DiceAnimationVector
        get() = DiceAnimationVector(
            x = entityData[ANIMATION_START_OFFSET_X].toDouble(),
            y = entityData[ANIMATION_START_OFFSET_Y].toDouble(),
            z = entityData[ANIMATION_START_OFFSET_Z].toDouble(),
        )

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

    init {
        setNoGravity(true)
    }

    /** 依 [AnimationStep.PlayMotion] 同步既有的 render 用 tracked data 欄位。 */
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) {
        entityData.set(ANIMATION_START_GAME_TIME, startGameTime)
        entityData.set(ANIMATION_DURATION_TICKS, step.durationTicks)
        entityData.set(ANIMATION_ARC_HEIGHT, step.arcHeight.toFloat())
        entityData.set(ANIMATION_START_OFFSET_X, step.startOffsetX.toFloat())
        entityData.set(ANIMATION_START_OFFSET_Y, step.startOffsetY.toFloat())
        entityData.set(ANIMATION_START_OFFSET_Z, step.startOffsetZ.toFloat())
        entityData.set(ANIMATION_START_POSE_ROTATION, step.startPoseRotationDegrees)
        entityData.set(ANIMATION_END_POSE_ROTATION, step.endPoseRotationDegrees)
        entityData.set(ANIMATION_EASE_ROTATION, step.easeRotation)
        entityData.set(ANIMATION_START_YAW_OFFSET, step.startYawOffsetDegrees)
        entityData.set(ANIMATION_LIFT_CARRY_LOWER, step.liftCarryLower)
        entityData.set(ANIMATION_LEAN, step.leanDegrees)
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

    /** 序列化姿態名稱。持久化仍使用名稱以避免 enum 重排影響存檔，理由同 [addAdditionalSaveData]。 */
    override fun serializeCustomStep(step: MahjongTilePose, nbt: CompoundTag) {
        nbt.putString(NBT_KEY_POSE, step.name)
    }

    /** 還原姿態名稱，非法值使用安全預設。 */
    override fun deserializeCustomStep(nbt: CompoundTag): MahjongTilePose = MahjongTilePose.fromNameOrDefault(nbt.getString(NBT_KEY_POSE))

    /**
     * 將牌標記為指定正式牌局桌子與場次管理。[tileAssetKey] 的 setter 會因此自動鎖定為 [UNKNOWN_TILE_ASSET_KEY]。
     *
     * 實體 UUID 必須是由 [matchId] 與 [tileId] 導出的那一個，見 [ManagedTileEntityIds.entityId]。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     * @param tileId 邏輯牌識別碼。
     */
    fun assignToTable(tableId: Uuid, matchId: Uuid, tileId: Uuid) {
        check(!level().isClientSide) { "Managed tiles must be assigned by the server" }
        check(uuid == ManagedTileEntityIds.entityId(matchId, tileId).toJavaUuid()) { "A managed tile must use the entity id derived from its match and tile" }
        managedByGame = true
        managedTableId = tableId
        managedMatchId = matchId
        logicalTileId = tileId
        TableBusySourceEvents.refresh(this)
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

    /** 依直立或平放姿態提供實際尺寸。 */
    override fun getDimensions(pose: Pose): EntityDimensions = when (tilePose) {
        MahjongTilePose.STANDING -> EntityDimensions.fixed(TILE_WIDTH, TILE_HEIGHT)
        MahjongTilePose.FACE_UP, MahjongTilePose.FACE_DOWN -> EntityDimensions.fixed(TILE_HEIGHT, TILE_DEPTH)
    }

    /**
     * 姿態同步後立即重算 bounding box，並保留切換前的底面高度。
     *
     * [refreshDimensions] 在 entity 由直立縮成平放尺寸時可能調整位置。重新以原本底面定位可避免模型與
     * bounding box 一起浮離所放置的表面。Server 本地更新與 client tracked data 同步都經過此入口。
     */
    override fun onSyncedDataUpdated(data: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(data)
        if (data == TILE_POSE) {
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
     * 牌局管理中的牌右鍵直接捨牌。
     *
     * 這裡先做一次廉價過濾：這張牌是否確實是互動玩家目前的手牌，過濾不過直接發布拒絕回饋、不送出
     * 指令，避免點別人的手牌、牌牆或牌河都各送一趟權威流程。[MahjongTableGameActionService.discard]
     * 內部仍會經過 `DiscardTileUseCase` 完整驗證（是否輪到這位玩家、振聽等規則限制），這裡的過濾
     * 只是提早擋掉明顯不合理的點擊，不是唯一防線。
     *
     * @param player 嘗試操作這張受牌局管理麻將牌的玩家。
     */
    private fun interactManaged(player: Player): InteractionResult {
        if (level().isClientSide) return InteractionResult.SUCCESS
        val serverPlayer = player as? ServerPlayer ?: return InteractionResult.PASS
        val tableId = managedTableId ?: return InteractionResult.PASS

        val playerId = player.uuid.toKotlinUuid()
        val tileId = logicalTileId ?: return InteractionResult.PASS
        val services = GlobalContext.get().get<WorldRuntimeHolder>().find((level() as ServerLevel).server, WorldEntryKind.BUSINESS)?.services ?: return InteractionResult.PASS
        val matchId = managedMatchId ?: return InteractionResult.PASS
        val game = services.authoritativeStore.state.value.games[tableId]
        when (val decision = ManagedTileInteraction.decide(game, matchId, playerId, tileId)) {
            // 牌屬於已經結束的那一場：與派送時才發現換場一樣回報桌況已改變。
            ManagedTileInteraction.TableChanged -> services.feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.TableChanged)
            ManagedTileInteraction.NotOwnHandTile -> services.feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.IllegalGameAction)
            is ManagedTileInteraction.Dispatch -> services.gameActionService.interactWithHandTile(serverPlayer, decision.tileId, decision.matchId)
        }
        return InteractionResult.CONSUME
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
        MahjongTileItem.writeTileAssetKey(it, tileAssetKey)
    }

    /** 創造模式中鍵複製自由牌。牌局管理中的牌不公開其隱藏牌面。 */
    override fun getPickResult(): ItemStack? = if (managedByGame) null else asItemStack()

    /** 初始化 client/server 同步的牌面、姿態與管理狀態。 */
    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(TILE_ASSET_KEY, UNKNOWN_TILE_ASSET_KEY)
        data.define(TILE_POSE, MahjongTilePose.STANDING.name)
        data.define(PHYSICAL_COLLISION_ENABLED, true)
        data.define(MANAGED_BY_GAME, false)
        data.define(MANAGED_TABLE_ID, "")
        data.define(MANAGED_MATCH_ID, "")
        data.define(MANAGED_TILE_ID, "")
        data.define(ANIMATING, false)
        data.define(ANIMATION_START_GAME_TIME, 0L)
        data.define(ANIMATION_DURATION_TICKS, 1)
        data.define(ANIMATION_ARC_HEIGHT, 0.0f)
        data.define(ANIMATION_START_OFFSET_X, 0.0f)
        data.define(ANIMATION_START_OFFSET_Y, 0.0f)
        data.define(ANIMATION_START_OFFSET_Z, 0.0f)
        data.define(ANIMATION_START_POSE_ROTATION, 0.0f)
        data.define(ANIMATION_END_POSE_ROTATION, 0.0f)
        data.define(ANIMATION_EASE_ROTATION, false)
        data.define(ANIMATION_START_YAW_OFFSET, 0.0f)
        data.define(ANIMATION_LIFT_CARRY_LOWER, false)
        data.define(ANIMATION_LEAN, 0.0f)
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
    override fun readAdditionalSaveData(nbt: CompoundTag) {
        val management = GameManagedEntityNbt.read(nbt)
        managedByGame = management.managedByGame
        managedTableId = management.tableId
        managedMatchId = management.matchId
        logicalTileId = nbt.getString(NBT_KEY_LOGICAL_TILE_ID).takeIf(String::isNotBlank)?.let(::parseCanonicalUuidOrNull)
        tileAssetKey = nbt.getString(NBT_KEY_TILE)
        tilePose = MahjongTilePose.fromNameOrDefault(nbt.getString(NBT_KEY_POSE))
        entityData.set(ACTION_POPUP_KIND, TileActionPopupKindNbt.read(nbt, NBT_KEY_ACTION_POPUP_KIND).name)
        entityData.set(ACTION_POPUP_START_GAME_TIME, nbt.getLong(NBT_KEY_ACTION_POPUP_START_GAME_TIME))
        entityData.set(ACTION_POPUP_END_GAME_TIME, nbt.getLong(NBT_KEY_ACTION_POPUP_END_GAME_TIME))
        entityData.set(MELD_ACTION_POPUP_TILES, nbt.getString(NBT_KEY_MELD_ACTION_POPUP_TILES))
        nonBlockingPresentationUntilGameTime = NonBlockingPresentationLeaseCodec.read(nbt)
        readAnimationQueueFromNbt(nbt)
        TableBusySourceEvents.refresh(this)
    }

    /** 將牌面、姿態、管理狀態與動畫佇列寫入世界存檔，理由同 [readAdditionalSaveData]。 */
    override fun addAdditionalSaveData(nbt: CompoundTag) {
        nbt.putString(NBT_KEY_TILE, tileAssetKey)
        nbt.putString(NBT_KEY_POSE, tilePose.name)
        GameManagedEntityNbt.write(nbt, managedByGame, managedTableId, managedMatchId)
        logicalTileId?.let { nbt.putString(NBT_KEY_LOGICAL_TILE_ID, it.toString()) }
        TileActionPopupKindNbt.write(nbt, NBT_KEY_ACTION_POPUP_KIND, actionPopupKind)
        nbt.putLong(NBT_KEY_ACTION_POPUP_START_GAME_TIME, actionPopupStartGameTime)
        nbt.putLong(NBT_KEY_ACTION_POPUP_END_GAME_TIME, actionPopupEndGameTime)
        nbt.putString(NBT_KEY_MELD_ACTION_POPUP_TILES, entityData[MELD_ACTION_POPUP_TILES])
        NonBlockingPresentationLeaseCodec.write(nbt, nonBlockingPresentationUntilGameTime)
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 麻將牌世界寬度。與 [MahjongTileTableLayout] 共用同一組數值來源。 */
        const val TILE_WIDTH = MahjongTileDimensions.TILE_WIDTH.toFloat()

        /** 麻將牌世界高度。 */
        const val TILE_HEIGHT = MahjongTileDimensions.TILE_HEIGHT.toFloat()

        /** 麻將牌世界深度。 */
        const val TILE_DEPTH = MahjongTileDimensions.TILE_DEPTH.toFloat()

        /** 牌面世界存檔 key。 */
        private const val NBT_KEY_TILE = "Tile"

        /** 姿態世界存檔 key。 */
        private const val NBT_KEY_POSE = "Pose"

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

        /** 同步是否正在播放運動動畫。 */
        private val ANIMATING: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步動畫開始的 server game time。 */
        private val ANIMATION_START_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.LONG)

        /** 同步動畫總長度（ticks）。 */
        private val ANIMATION_DURATION_TICKS: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.INT)

        /** 同步動畫拋物線最高額外高度。 */
        private val ANIMATION_ARC_HEIGHT: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對終點的 X 偏移。 */
        private val ANIMATION_START_OFFSET_X: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對終點的 Y 偏移。 */
        private val ANIMATION_START_OFFSET_Y: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對終點的 Z 偏移。 */
        private val ANIMATION_START_OFFSET_Z: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongTileEntity::class.java, EntityDataSerializers.FLOAT)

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
