package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.stick.MahjongScoringStickDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.MatchOwnedTableProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.AnimatedMahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.GameManagedEntityNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropIdentityNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongScoringStickItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import net.minecraft.nbt.CompoundTag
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
 * 可自由放置的麻將點棒 entity。
 *
 * 正式牌局中由規則的桌面物件描述擺上桌（例如日麻的立直棒與積棒），管理中的 entity 由
 * [managedByGame]／[managedTableId] 區分自由放置模式，比照 [MahjongTileEntity] 的雙態設計。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongScoringStickEntity(
    type: EntityType<out MahjongScoringStickEntity> = ModEntities.mahjongScoringStick,
    world: Level,
) : AnimatedMahjongEntity<Nothing>(type, world),
    MatchOwnedTableProp,
    RecheckedManagedEntity {
    /** 目前的點棒面額。 */
    var denomination: MahjongScoringStickDenomination
        get() = MahjongScoringStickDenomination.fromNameOrDefault(entityData[DENOMINATION])
        set(value) = entityData.set(DENOMINATION, value.name)

    /** 規則桌面物件的穩定 ID。自由放置點棒為空字串。 */
    var tablePropPlacementId: String = ""

    /** 建立此展示物件的規則模組。 */
    var tablePropRuleModuleId: String = ""

    /** 是否由正式牌局管理。管理中的點棒不接受自由放置互動。 */
    var managedByGame: Boolean
        get() = entityData[MANAGED_BY_GAME]
        set(value) = entityData.set(MANAGED_BY_GAME, value)

    /** 正式牌局所屬麻將桌。自由放置點棒為 null。 */
    override var managedTableId: Uuid?
        get() = entityData[MANAGED_TABLE_ID]
            .takeIf(String::isNotBlank)
            ?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /** 正式牌局所屬場次。自由放置點棒為 null。只在伺服器端使用。 */
    override var managedMatchId: Uuid? = null
        private set

    /** 是否正在播放由伺服器啟動的掉落動畫，理由同 [MahjongTileEntity.animating]。 */
    var animating: Boolean
        get() = entityData[ANIMATING]
        private set(value) = entityData.set(ANIMATING, value)

    /** 動畫開始時的 server game time。 */
    val animationStartGameTime: Long
        get() = entityData[ANIMATION_START_GAME_TIME]

    /** 動畫總長度，以 server ticks 表示。 */
    val animationDurationTicks: Int
        get() = entityData[ANIMATION_DURATION_TICKS]

    /** 拋物線最高額外高度。點棒掉落固定為純直落，恆為 `0`。 */
    val animationArcHeight: Double
        get() = entityData[ANIMATION_ARC_HEIGHT].toDouble()

    /** 動畫起點相對 entity 最終位置的向量。 */
    val animationStartOffset: DiceAnimationVector
        get() = DiceAnimationVector(
            x = entityData[ANIMATION_START_OFFSET_X].toDouble(),
            y = entityData[ANIMATION_START_OFFSET_Y].toDouble(),
            z = entityData[ANIMATION_START_OFFSET_Z].toDouble(),
        )

    init {
        setNoGravity(true)
    }

    /** 管理中的積棒以所屬場次判斷擁有者，見 [ManagedEntityOwnership]；自由放置的點棒不受管理。 */
    override fun managedOwnership(level: ServerLevel): ManagedOwnership? = if (managedByGame) {
        ManagedEntityOwnership.ofMatch(level, managedTableId, managedMatchId)
    } else {
        null
    }

    /** 點棒扁平輕薄，不提供物理阻擋，僅供視線選取。 */
    override fun canBeCollidedWith(): Boolean = false

    /** 點棒不參與一般 entity 推擠。 */
    override fun isPushable(): Boolean = false

    /** 允許玩家視線 raycast 選取點棒，以執行右鍵互動。 */
    override fun isPickable(): Boolean = !isRemoved

    /** 允許自由放置點棒成為左鍵回收目標。 */
    override fun isAttackable(): Boolean = !isRemoved && !managedByGame

    /**
     * 右鍵自由放置點棒時循環面額。管理中的點棒不接受此互動。
     *
     * @param player 進行互動的玩家。
     * @param hand 玩家使用的手。
     */
    override fun interact(player: Player, hand: InteractionHand): InteractionResult {
        if (managedByGame) return InteractionResult.PASS
        if (level().isClientSide) return InteractionResult.SUCCESS
        denomination = denomination.next()
        return InteractionResult.CONSUME
    }

    /**
     * 左鍵回收自由放置點棒。創造模式只移除 entity。管理中的點棒不能被回收。
     *
     * @param attacker 發起攻擊的 entity。非玩家不會回收點棒。
     */
    override fun skipAttackInteraction(attacker: Entity): Boolean {
        if (managedByGame) return false
        val player = attacker as? Player ?: return false
        if (!level().isClientSide) {
            if (!player.abilities.instabuild) spawnAtLocation(asItemStack())
            playSound(SoundEvents.ITEM_FRAME_BREAK, 1.0f, 1.0f)
            discard()
        }
        return true
    }

    /**
     * 將點棒標記為指定正式牌局桌子與場次管理。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     */
    override fun assignMatchOwner(tableId: Uuid, matchId: Uuid) {
        check(!level().isClientSide) { "Managed scoring sticks must be assigned by the server" }
        managedByGame = true
        managedTableId = tableId
        managedMatchId = matchId
    }

    /**
     * 排定落下動畫，供積棒／立直棒的 presenter 共用——呼叫前應已經 `moveTo` 到最終
     * 落點，真實座標全程不變，只有 render 端的視覺位移從 [DROP_HEIGHT] 內插回 `0`，手法比照
     * `EntityMahjongTileWallPresenter.startWallDropAnimations` 牌牆掉落動畫（已在最終位置、`startOffsetY`
     * 為正值即可，不需要像寶牌揭示動畫那樣額外 `Teleport` 到半空起點——那是因為寶牌指示牌揭示前已經
     * 停在牌牆位置，需要先「真的」抬起來才能翻面。積棒是全新生成的 entity，從一開始就能直接以視覺
     * 位移表達「從上方落下」，不需要移動真實座標）。
     */
    fun enqueueDropAnimation() {
        check(!level().isClientSide) { "Scoring stick drop animation must be started by the server" }
        enqueue(
            step = AnimationStep.PlayMotion(
                durationTicks = DROP_DURATION_TICKS,
                arcHeight = 0.0,
                startOffsetX = 0.0,
                startOffsetY = DROP_HEIGHT,
                startOffsetZ = 0.0,
                startPoseRotationDegrees = 0.0f,
                endPoseRotationDegrees = 0.0f,
            ),
        )
    }

    /**
     * 依 [AnimationStep.PlayMotion] 同步既有的 render 用 tracked data 欄位，理由同 [MahjongTileEntity.applyPlayMotion]。
     *
     * @param step 已排程的點棒落下動畫設定。
     * @param startGameTime 動畫的絕對開始遊戲時間。
     */
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) {
        entityData.set(ANIMATION_START_GAME_TIME, startGameTime)
        entityData.set(ANIMATION_DURATION_TICKS, step.durationTicks)
        entityData.set(ANIMATION_ARC_HEIGHT, step.arcHeight.toFloat())
        entityData.set(ANIMATION_START_OFFSET_X, step.startOffsetX.toFloat())
        entityData.set(ANIMATION_START_OFFSET_Y, step.startOffsetY.toFloat())
        entityData.set(ANIMATION_START_OFFSET_Z, step.startOffsetZ.toFloat())
        animating = true
    }

    /** 動畫播完，render 端不再需要內插，實際邏輯位置早已是 [enqueueDropAnimation] 呼叫前設定好的終點。 */
    override fun onPlayMotionCompleted() {
        animating = false
    }

    /**
     * 點棒沒有專屬瞬間動作，這三個方法永遠不會被呼叫（[Nothing] 沒有任何實例）。
     *
     * @param step 不存在的自訂動畫步驟。
     */
    override fun applyCustomStep(step: Nothing) = step

    /**
     * 點棒沒有可序列化的自訂動畫步驟。
     *
     * @param step 不存在的自訂動畫步驟。
     * @param nbt 原定接收動畫資料的 NBT compound。
     */
    override fun serializeCustomStep(step: Nothing, nbt: CompoundTag) = step

    /**
     * 點棒沒有可還原的自訂動畫步驟。
     *
     * @param nbt 原定提供動畫資料的 NBT compound。
     */
    override fun deserializeCustomStep(nbt: CompoundTag): Nothing = error("MahjongScoringStickEntity never enqueues AnimationStep.Custom")

    /** 建立保留目前面額的點棒物品。 */
    private fun asItemStack(): ItemStack = ItemStack(ModItems.MAHJONG_SCORING_STICK).also {
        MahjongScoringStickItem.writeDenomination(it, denomination)
    }

    /** 創造模式中鍵複製自由點棒。牌局管理中的點棒不提供物品。 */
    override fun getPickResult(): ItemStack? = if (managedByGame) null else asItemStack()

    /** 初始化 client/server 同步的面額、管理狀態與動畫欄位。 */
    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(DENOMINATION, MahjongScoringStickDenomination.P100.name)
        data.define(MANAGED_BY_GAME, false)
        data.define(MANAGED_TABLE_ID, "")
        data.define(ANIMATING, false)
        data.define(ANIMATION_START_GAME_TIME, 0L)
        data.define(ANIMATION_DURATION_TICKS, 1)
        data.define(ANIMATION_ARC_HEIGHT, 0.0f)
        data.define(ANIMATION_START_OFFSET_X, 0.0f)
        data.define(ANIMATION_START_OFFSET_Y, 0.0f)
        data.define(ANIMATION_START_OFFSET_Z, 0.0f)
    }

    /**
     * 從世界存檔還原面額、管理狀態與動畫佇列，非法值使用安全預設。動畫佇列一併還原理由同
     * [MahjongTileEntity.readAdditionalSaveData]。
     *
     * @param nbt entity 的持久化資料。
     */
    override fun readAdditionalSaveData(nbt: CompoundTag) {
        val identity = TablePropIdentityNbt.read(nbt)
        tablePropPlacementId = identity?.placementId.orEmpty()
        tablePropRuleModuleId = identity?.ruleModuleId.orEmpty()
        denomination = MahjongScoringStickDenominationNbt.read(nbt)
        val management = GameManagedEntityNbt.read(nbt)
        managedByGame = management.managedByGame
        managedTableId = management.tableId
        managedMatchId = management.matchId
        readAnimationQueueFromNbt(nbt)
    }

    /**
     * 將面額、管理狀態與動畫佇列寫入世界存檔。
     *
     * @param nbt 接收 entity 持久化資料的 NBT。
     */
    override fun addAdditionalSaveData(nbt: CompoundTag) {
        TablePropIdentityNbt.write(nbt, tablePropPlacementId, tablePropRuleModuleId)
        MahjongScoringStickDenominationNbt.write(nbt, denomination)
        GameManagedEntityNbt.write(nbt, managedByGame, managedTableId, managedMatchId)
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 點棒世界寬度。與 [MahjongScoringStickDimensions] 共用同一組數值來源。 */
        const val STICK_WIDTH = MahjongScoringStickDimensions.STICK_WIDTH.toFloat()

        /** 點棒世界高度（厚度）。 */
        const val STICK_HEIGHT = MahjongScoringStickDimensions.STICK_HEIGHT.toFloat()

        /** 點棒掉落動畫的半空起點高度，相對落點的世界 Y 偏移。 */
        const val DROP_HEIGHT: Double = 0.4

        /** 點棒掉落動畫的時長。 */
        const val DROP_DURATION_TICKS: Int = 6

        /** 以名稱同步目前面額。 */
        private val DENOMINATION: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.STRING)

        /** 同步是否由正式牌局管理。 */
        private val MANAGED_BY_GAME: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步正式點棒所屬麻將桌 UUID。空字串表示自由放置。 */
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.STRING)

        /** 同步是否正在播放掉落動畫。 */
        private val ANIMATING: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步動畫開始的 server game time。 */
        private val ANIMATION_START_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.LONG)

        /** 同步動畫總長度（ticks）。 */
        private val ANIMATION_DURATION_TICKS: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.INT)

        /** 同步動畫拋物線最高額外高度。 */
        private val ANIMATION_ARC_HEIGHT: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對終點的 X 偏移。 */
        private val ANIMATION_START_OFFSET_X: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對終點的 Y 偏移。 */
        private val ANIMATION_START_OFFSET_Y: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步動畫起點相對終點的 Z 偏移。 */
        private val ANIMATION_START_OFFSET_Z: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(MahjongScoringStickEntity::class.java, EntityDataSerializers.FLOAT)
    }
}
