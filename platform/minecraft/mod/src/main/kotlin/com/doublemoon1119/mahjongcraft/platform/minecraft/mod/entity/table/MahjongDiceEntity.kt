package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceRollAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.AnimatedMahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.DisplayVerdict
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.GameManagedEntityNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ServerConfirmedDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ServerConfirmedDisplayEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyContribution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusySources
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readFloat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readLong
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import kotlin.uuid.Uuid

/**
 * 可自由放置並保存朝上點數的麻將骰子 entity。
 *
 * - 遊戲管理的骰子屬於一次投擲（[ServerConfirmedDisplayEntity]），伺服器確認那次投擲仍有效才顯示，否則移除。
 * - 玩家自由放置的骰子不受確認影響。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongDiceEntity(
    type: EntityType<out MahjongDiceEntity>,
    world: Level,
) : AnimatedMahjongEntity<Nothing>(type, world),
    RecheckedManagedEntity,
    ServerConfirmedDisplayEntity,
    TableBusySource {
    /** 目前朝上的點數。非法 tracked value 使用一點。 */
    var point: MahjongDicePoint
        get() = MahjongDicePoint.fromValueOrDefault(entityData[POINT])
        set(value) = entityData.set(POINT, value.value)

    /** 是否由正式牌局管理。管理中的骰子不接受測試互動。 */
    var managedByGame: Boolean
        get() = entityData[MANAGED_BY_GAME]
        set(value) = entityData.set(MANAGED_BY_GAME, value)

    /** 正式骰子所屬麻將桌。自由放置骰子為 null。 */
    override var managedTableId: Uuid?
        get() = entityData[MANAGED_TABLE_ID]
            .takeIf(String::isNotBlank)
            ?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /** 正式骰子所屬場次。自由放置骰子為 null。只在伺服器端使用。 */
    var managedMatchId: Uuid? = null
        private set

    /** 是否正在播放由伺服器啟動的投擲動畫。 */
    var rolling: Boolean
        get() = entityData[ROLLING]
        private set(value) = entityData.set(ROLLING, value)

    /** 伺服器已確認所屬投擲仍有效。不寫入存檔，載入後為 false。 */
    val displayConfirmed: Boolean
        get() = entityData[DISPLAY_CONFIRMED]

    /** 可以顯示：自由放置，或遊戲管理且已確認。 */
    val displayable: Boolean
        get() = !managedByGame || displayConfirmed

    /** 所屬投擲（伺服器端）。自由放置的骰子為 null。 */
    private var rollKey: Uuid? = null

    /** 這次投擲的觀看截止時間（伺服器端），由 [startRoll] 算出。沒有投擲時為 null。 */
    private var viewingEndGameTime: Long? = null

    /** 用來確定性重建動畫路徑與翻滾軸的 seed。 */
    val animationSeed: Long
        get() = entityData[ANIMATION_SEED]

    /** 動畫開始時的 server game time。 */
    val animationStartGameTime: Long
        get() = entityData[ANIMATION_START_GAME_TIME]

    /** 玩家手部附近起點相對 entity 最終落點的向量。 */
    val animationStartOffset: DiceAnimationVector
        get() = DiceAnimationVector(
            x = entityData[ANIMATION_START_OFFSET_X].toDouble(),
            y = entityData[ANIMATION_START_OFFSET_Y].toDouble(),
            z = entityData[ANIMATION_START_OFFSET_Z].toDouble(),
        )

    init {
        setNoGravity(true)
    }

    /** 骰子只提供視線選取，不阻擋玩家或其他 entity。 */
    override fun canBeCollidedWith(): Boolean = false

    /** 骰子不參與一般 entity 推擠。 */
    override fun isPushable(): Boolean = false

    /**
     * 看得到且停在落點的骰子才能被準星選取。
     *
     * - 不顯示（遊戲管理而未確認、隱藏中）或投擲中的骰子不能選取，點擊穿過它落到後面的方塊。投擲中的畫面沿飛行路徑移動，
     *   實體卻停在落點。
     */
    override fun isPickable(): Boolean = !isRemoved && displayable && !isInvisible && !rolling

    /** 允許自由放置骰子成為左鍵回收目標。 */
    override fun isAttackable(): Boolean = !isRemoved && !managedByGame && !rolling

    /** 右鍵自由放置骰子時循環朝上點數。 */
    override fun interact(player: Player, hand: InteractionHand): InteractionResult {
        if (managedByGame || rolling) return InteractionResult.PASS
        if (!level().isClientSide) point = point.next()
        return if (level().isClientSide) InteractionResult.SUCCESS else InteractionResult.CONSUME
    }

    /** 左鍵回收自由放置骰子。創造模式只移除 entity。 */
    override fun skipAttackInteraction(attacker: Entity): Boolean {
        val player = attacker as? Player ?: return false
        if (managedByGame || rolling) return false
        if (!level().isClientSide) {
            if (!player.abilities.instabuild) spawnAtLocation(ItemStack(ModItems.MAHJONG_DICE))
            playSound(SoundEvents.ITEM_FRAME_BREAK, 1.0f, 1.0f)
            discard()
        }
        return true
    }

    /**
     * 啟動一次已由伺服器決定結果的投擲動畫。
     *
     * - [startDelayTicks] 是開始播放前的延遲（例如等牌牆掉落動畫播完），以動畫佇列的 [AnimationStep.WaitUntil] 表達，
     *   呼叫端不另外延遲呼叫。這段延遲隨佇列持久化，撐得過伺服器重啟，見 [AnimatedMahjongEntity] KDoc。
     * - [sharedViewingEndGameTime] 讓同一次投擲中不同 stagger 的骰子維持到相同絕對截止時間。未提供時沿用單顆骰子的自然截止時間。
     * - 動畫播完後在骰子自己的佇列尾端接一段 [DiceRollAnimationSpec.EXTRA_VIEWING_TICKS] 的等待。
     *   點數落定後佇列（[isAnimating]）仍維持忙碌一小段時間，讓玩家看清楚點數。
     * - 佇列播完（含這段緩衝）時，[tick] 讓骰子自我 [discard]，見該方法 KDoc。
     * - 呼叫當下就設為隱藏，到開始擲的那個 tick 才由佇列顯示並同時開始擲。在加入世界之前呼叫時，骰子加入世界時已是隱藏，
     *   沒有開始前的等待時也不會先停在落點上被看到。
     *
     * @param finalPoint 伺服器決定的最終朝上點數。
     * @param seed 重建確定性動畫所用的亂數種子。
     * @param startDelayTicks 動畫開始前等待的 tick 數。
     * @param startOffset 玩家手部附近起點相對最終落點的位移。
     * @param sharedViewingEndGameTime 可選的共用絕對觀看截止時間。未提供時使用單顆骰子的自然截止時間。
     */
    fun startRoll(
        finalPoint: MahjongDicePoint,
        seed: Long,
        startDelayTicks: Int,
        startOffset: DiceAnimationVector,
        sharedViewingEndGameTime: Long? = null,
    ) {
        check(!level().isClientSide) { "Dice rolls must be started by the server" }
        point = finalPoint
        entityData.set(ANIMATION_SEED, seed)
        entityData.set(ANIMATION_START_OFFSET_X, startOffset.x.toFloat())
        entityData.set(ANIMATION_START_OFFSET_Y, startOffset.y.toFloat())
        entityData.set(ANIMATION_START_OFFSET_Z, startOffset.z.toFloat())
        val rollStartGameTime = level().gameTime + startDelayTicks
        val naturalViewingEndGameTime = rollStartGameTime + DiceRollAnimationSpec.DEFAULT_DURATION_TICKS + DiceRollAnimationSpec.EXTRA_VIEWING_TICKS
        val viewingEndGameTime = sharedViewingEndGameTime?.also { sharedEnd ->
            require(sharedEnd >= naturalViewingEndGameTime) { "Shared dice viewing end must not shorten the presentation" }
        } ?: naturalViewingEndGameTime
        this.viewingEndGameTime = viewingEndGameTime
        isInvisible = true
        enqueueAll(
            steps = buildList {
                DiceRollAnimationSpec().landingSoundCues(seed).forEach { cue ->
                    val playAtGameTime = rollStartGameTime + cue.tickOffset
                    add(
                        element = AnimationStep.PlaySound(
                            soundId = MahjongAnimationSounds.DICE_LAND,
                            volume = cue.volume,
                            pitch = cue.pitch,
                            playAtGameTime = playAtGameTime,
                            expiresAtGameTime = playAtGameTime + MahjongAnimationSounds.EVENT_GRACE_TICKS,
                        ),
                    )
                }
                addAll(
                    elements = listOf(
                        AnimationStep.SetInvisible(true),
                        AnimationStep.WaitUntil(rollStartGameTime),
                        AnimationStep.SetInvisible(false),
                        AnimationStep.PlayMotion(
                            durationTicks = DiceRollAnimationSpec.DEFAULT_DURATION_TICKS,
                            arcHeight = 0.0,
                            startOffsetX = 0.0,
                            startOffsetY = 0.0,
                            startOffsetZ = 0.0,
                            startPoseRotationDegrees = 0.0f,
                            endPoseRotationDegrees = 0.0f,
                        ),
                        AnimationStep.WaitUntil(viewingEndGameTime),
                    ),
                )
            },
        )
    }

    /** 骰子的實際投擲曲線由 client renderer 依 [animationSeed] 等欄位確定性重建，不需要 [AnimationStep.PlayMotion] 的拋物線／姿態旋轉參數。 */
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) {
        entityData.set(ANIMATION_START_GAME_TIME, startGameTime)
        rolling = true
    }

    /** 投擲動畫播完，實際邏輯位置維持落點不變（骰子動畫全程不移動真實座標，只有畫面位移）。 */
    override fun onPlayMotionCompleted() {
        rolling = false
    }

    /** 骰子沒有專屬瞬間動作，這三個方法永遠不會被呼叫（[Nothing] 沒有任何實例）。 */
    override fun applyCustomStep(step: Nothing) = step

    override fun serializeCustomStep(step: Nothing, nbt: CompoundTag) = step

    override fun deserializeCustomStep(nbt: CompoundTag): Nothing = error("MahjongDiceEntity never enqueues AnimationStep.Custom")

    /**
     * 將骰子標記為指定正式牌局桌子的一次投擲管理。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     * @param rollKey 所屬投擲，呼叫者已在 [com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls] 登記。
     */
    fun assignToTable(tableId: Uuid, matchId: Uuid, rollKey: Uuid) {
        check(!level().isClientSide) { "Managed dice must be assigned by the server" }
        managedByGame = true
        managedTableId = tableId
        managedMatchId = matchId
        this.rollKey = rollKey
        TableBusySources.refresh(this)
    }

    override val busyTableId: Uuid?
        get() = managedTableId

    /** 佇列還有步驟時讓所屬牌桌整桌忙碌。 */
    override fun busyContributions(dimensionId: String): List<TableBusyContribution> = if (isAnimating) listOf(TableBusyContribution(TableBusyKind.WHOLE_TABLE, dimensionId)) else emptyList()

    override fun onAnimationQueueChanged() = TableBusySources.refresh(this)

    /** 生成時由呈現者確認：呼叫者剛登記這次投擲。 */
    fun confirmDisplay() {
        check(!level().isClientSide) { "Dice display must be confirmed by the server" }
        entityData.set(DISPLAY_CONFIRMED, true)
    }

    override fun resetDisplayConfirmation() {
        entityData.set(DISPLAY_CONFIRMED, false)
    }

    /**
     * 管理中的骰子（`managedByGame`）動畫佇列播完（含 [startRoll] 尾端接的
     * [DiceRollAnimationSpec.EXTRA_VIEWING_TICKS] 觀看緩衝）就自我 [discard]，直接用
     * [AnimatedMahjongEntity.isAnimating]（佇列是否還有東西）判斷，不需要另外自己計算「該存在多久」。
     *
     * 骰子立刻生成，「等牌牆掉落動畫播完」這段等待是佇列最前面的 `AnimationStep.WaitUntil` step（見
     * [startRoll]），所以生成時間點不等於動畫開始播放的時間點。不能從生成那一刻起算固定 tick 數，否則
     * 等待會被算進存在時間，動畫（含尾端觀看緩衝）還沒播完就消失。以佇列是否還有東西判斷沒有這個落差，
     * 也沿用佇列跨世界重新載入的持久化，不必另外處理重新載入時一次補跑大量 tick 的情況。
     *
     * 管理中的骰子先確認所屬場次仍是場地目前的場次（見 [ManagedEntityOwnership]），不是就移除；
     * 再依 [DiceRollDisplay.verdict] 確認所屬投擲：
     * - 仍有效、未到截止時間：確認並照常推進。
     * - 已無效、已到截止時間或資料不完整：移除，不推進。
     * - 世界執行期間的服務無法取得：不確認也不推進。
     */
    override fun tick() {
        if (!level().isClientSide && managedByGame) {
            when (ManagedEntityOwnership.ofMatch(level() as ServerLevel, managedTableId, managedMatchId)) {
                ManagedOwnership.GONE -> return discard()
                ManagedOwnership.UNKNOWN -> return
                ManagedOwnership.CURRENT -> if (!confirmManagedRoll()) return
            }
        }
        super.tick()
        if (level().isClientSide) return
        if (managedByGame && !isAnimating) discard()
    }

    /** 管理中的骰子依 [tick] 的擁有者與投擲判斷處理，不推進。 */
    override fun recheckManagement(level: ServerLevel) {
        if (!managedByGame) return
        when (ManagedEntityOwnership.ofMatch(level, managedTableId, managedMatchId)) {
            ManagedOwnership.GONE -> discard()
            ManagedOwnership.UNKNOWN -> Unit
            ManagedOwnership.CURRENT -> confirmManagedRoll()
        }
    }

    /**
     * 確認所屬投擲。
     *
     * @return 可以照常推進時為 true。
     */
    private fun confirmManagedRoll(): Boolean {
        val level = level() as ServerLevel
        return when (DiceRollDisplay.verdict(rollKey, viewingEndGameTime, level.gameTime, DiceRollDisplay.activeRolls(level))) {
            DisplayVerdict.Confirm -> {
                if (!displayConfirmed) entityData.set(DISPLAY_CONFIRMED, true)
                true
            }
            DisplayVerdict.Discard -> {
                discard()
                false
            }
            DisplayVerdict.Wait -> false
        }
    }

    /** 初始化 client/server 同步的點數與管理狀態。 */
    /** 客戶端套用確認狀態時通知開發工具的探針，見 [ServerConfirmedDisplay.confirmationSynced]。 */
    override fun onSyncedDataUpdated(data: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(data)
        if (data == DISPLAY_CONFIRMED) ServerConfirmedDisplay.confirmationSynced(this, displayConfirmed)
    }

    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(POINT, MahjongDicePoint.ONE.value)
        data.define(MANAGED_BY_GAME, false)
        data.define(MANAGED_TABLE_ID, "")
        data.define(ROLLING, false)
        data.define(DISPLAY_CONFIRMED, false)
        data.define(ANIMATION_SEED, 0L)
        data.define(ANIMATION_START_GAME_TIME, 0L)
        data.define(ANIMATION_START_OFFSET_X, 0.0f)
        data.define(ANIMATION_START_OFFSET_Y, 0.0f)
        data.define(ANIMATION_START_OFFSET_Z, 0.0f)
    }

    /**
     * 從世界存檔還原點數、管理狀態、動畫佇列與投擲動畫本身的參數，非法值使用安全預設。
     *
     * [ANIMATION_SEED]／[ANIMATION_START_OFFSET_X]／`Y`／`Z` 額外持久化——這幾個欄位是 [startRoll]
     * 在動畫佇列排定 [AnimationStep.PlayMotion] 之前就先設定好的骰子專屬投擲參數（骰子的投擲曲線由
     * client renderer 依 [animationSeed] 確定性重建，不是通用 [AnimationStep.PlayMotion] 拋物線／姿態
     * 旋轉那一套，見 [applyPlayMotion]），不屬於 [writeAnimationQueueToNbt] 涵蓋的佇列本身，需要另外
     * 持久化，否則世界重新載入後骰子動畫恢復播放時會用到歸零的預設值，畫面會跳掉。[ANIMATION_START_GAME_TIME]／
     * [ROLLING] 不需要另外持久化——[readAnimationQueueFromNbt] 若發現佇列裡有已經啟動中的
     * [AnimationStep.PlayMotion] 會自動重新呼叫 [applyPlayMotion] 補回這兩者，見該方法 KDoc。
     *
     * 所屬投擲與觀看截止時間也寫入存檔；遊戲管理的骰子缺少任一項時，下一次 tick 移除。確認不寫入存檔，載入後為未確認。
     */
    override fun readSavedData(nbt: CompoundTag) {
        point = MahjongDicePoint.fromValueOrDefault(nbt.readInt(NBT_KEY_POINT))
        val management = GameManagedEntityNbt.read(nbt)
        managedByGame = management.managedByGame
        managedTableId = management.tableId
        managedMatchId = management.matchId
        entityData.set(ANIMATION_SEED, nbt.readLong(NBT_KEY_ANIMATION_SEED))
        entityData.set(ANIMATION_START_OFFSET_X, nbt.readFloat(NBT_KEY_ANIMATION_START_OFFSET_X))
        entityData.set(ANIMATION_START_OFFSET_Y, nbt.readFloat(NBT_KEY_ANIMATION_START_OFFSET_Y))
        entityData.set(ANIMATION_START_OFFSET_Z, nbt.readFloat(NBT_KEY_ANIMATION_START_OFFSET_Z))
        rollKey = DiceRollDisplay.readRollKey(nbt)
        viewingEndGameTime = if (nbt.hasTag(NBT_KEY_VIEWING_END_GAME_TIME, Tag.TAG_LONG)) nbt.readLong(NBT_KEY_VIEWING_END_GAME_TIME) else null
        entityData.set(DISPLAY_CONFIRMED, false)
        rolling = false
        readAnimationQueueFromNbt(nbt)
        TableBusySources.refresh(this)
    }

    /** 將點數、管理狀態、動畫佇列與投擲動畫本身的參數寫入世界存檔，理由同 [readSavedData]。 */
    override fun writeSavedData(nbt: CompoundTag) {
        nbt.putInt(NBT_KEY_POINT, point.value)
        GameManagedEntityNbt.write(nbt, managedByGame, managedTableId, managedMatchId)
        nbt.putLong(NBT_KEY_ANIMATION_SEED, animationSeed)
        nbt.putFloat(NBT_KEY_ANIMATION_START_OFFSET_X, entityData[ANIMATION_START_OFFSET_X])
        nbt.putFloat(NBT_KEY_ANIMATION_START_OFFSET_Y, entityData[ANIMATION_START_OFFSET_Y])
        nbt.putFloat(NBT_KEY_ANIMATION_START_OFFSET_Z, entityData[ANIMATION_START_OFFSET_Z])
        DiceRollDisplay.writeRollKey(nbt, rollKey)
        viewingEndGameTime?.let { nbt.putLong(NBT_KEY_VIEWING_END_GAME_TIME, it) } ?: nbt.remove(NBT_KEY_VIEWING_END_GAME_TIME)
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 骰子世界邊長。 */
        const val SIZE = 0.125f

        /** 點數世界存檔 key。 */
        private const val NBT_KEY_POINT = "Point"

        /** 投擲動畫 seed 世界存檔 key。 */
        private const val NBT_KEY_ANIMATION_SEED = "AnimationSeed"

        /** 投擲動畫起點 X 偏移世界存檔 key。 */
        private const val NBT_KEY_ANIMATION_START_OFFSET_X = "AnimationStartOffsetX"

        /** 投擲動畫起點 Y 偏移世界存檔 key。 */
        private const val NBT_KEY_ANIMATION_START_OFFSET_Y = "AnimationStartOffsetY"

        /** 投擲動畫起點 Z 偏移世界存檔 key。 */
        private const val NBT_KEY_ANIMATION_START_OFFSET_Z = "AnimationStartOffsetZ"

        /** 觀看截止時間世界存檔 key。 */
        private const val NBT_KEY_VIEWING_END_GAME_TIME = "ViewingEndGameTime"

        /** 同步目前朝上的點數值。 */
        private val POINT: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.INT)

        /** 同步是否由正式牌局管理。 */
        private val MANAGED_BY_GAME: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步正式骰子所屬麻將桌 UUID。空字串表示自由放置。 */
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.STRING)

        /** 同步目前是否正在播放投擲動畫。 */
        private val ROLLING: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步伺服器是否已確認所屬投擲。 */
        private val DISPLAY_CONFIRMED: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步確定性動畫 seed。 */
        private val ANIMATION_SEED: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.LONG)

        /** 同步動畫開始的 server game time。 */
        private val ANIMATION_START_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.LONG)

        /** 同步動畫起點相對落點的 X 偏移。 */
        private val ANIMATION_START_OFFSET_X: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對落點的 Y 偏移。 */
        private val ANIMATION_START_OFFSET_Y: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對落點的 Z 偏移。 */
        private val ANIMATION_START_OFFSET_Z: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongDiceEntity::class.java, EntityDataSerializers.FLOAT)
    }
}
