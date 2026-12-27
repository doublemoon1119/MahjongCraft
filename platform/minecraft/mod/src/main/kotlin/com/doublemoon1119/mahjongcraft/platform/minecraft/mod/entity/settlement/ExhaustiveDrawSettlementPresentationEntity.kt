package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.HiddenDebugHitboxEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementSounds
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import kotlin.uuid.Uuid

/**
 * 統一流局結算舞台。Entity 只同步起訖關鍵影格。client 依絕對遊戲時間重建分數與排行動畫。
 *
 * @param type 流局結算實體種類。
 * @param world 實體所屬世界。
 */
class ExhaustiveDrawSettlementPresentationEntity(
    type: EntityType<out ExhaustiveDrawSettlementPresentationEntity>,
    world: Level,
) : TablePresentationEntity(type, world),
    HiddenDebugHitboxEntity,
    PagedSettlementPanel {

    /** 所屬麻將桌。 */
    override val managedTableId: Uuid?
        get() = entityData[TABLE_ID].takeIf(String::isNotBlank)?.let { parseCanonicalUuidOrNull(it) }

    /** 舞台開始的絕對遊戲時間。 */
    override val startGameTime: Long get() = entityData[START_GAME_TIME]

    /** 舞台結束的絕對遊戲時間。 */
    override val endGameTime: Long get() = entityData[END_GAME_TIME]

    /** 完整 namespaced 流局原因 ID。 */
    val reasonId: String get() = entityData[REASON_ID]

    /** 本局有人胡牌後繼續打、之後才摸完牌牆。這時標題是本局結束，不是流局原因。 */
    val afterWins: Boolean get() = entityData[AFTER_WINS]

    /** 全部座位的排行關鍵影格。 */
    val players: List<ExhaustiveDrawSettlementPlayerSnapshot>
        get() = decodePlayers(entityData[PLAYERS])

    /** 是否需要先呈現實際等待牌。單純的流局宣告不占用獨立階段。 */
    val hasInformationPhase: Boolean get() = players.any { it.waitingTileAssetKeys.isNotEmpty() }

    init {
        setNoGravity(true)
    }

    /**
     * 生成前設定完整且不可變的舞台資料。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param startGameTime 舞台開始的絕對遊戲時間。
     * @param reasonId 流局原因的完整 namespaced ID。
     * @param players 全部座位的結算關鍵影格。
     * @param afterWins 本局有人胡牌後繼續打、之後才摸完牌牆時為 true。
     */
    fun configure(
        tableId: Uuid,
        startGameTime: Long,
        reasonId: String,
        players: List<ExhaustiveDrawSettlementPlayerSnapshot>,
        afterWins: Boolean,
    ) {
        check(!level().isClientSide) { "Round settlement stage must be configured by the server" }
        require(players.isNotEmpty()) { "Round settlement must contain at least one player" }
        require(reasonId.isNotBlank()) { "Round settlement reason ID must not be blank" }
        entityData.set(TABLE_ID, tableId.toString())
        entityData.set(START_GAME_TIME, startGameTime)
        entityData.set(END_GAME_TIME, startGameTime + durationTicks(players))
        entityData.set(REASON_ID, reasonId)
        entityData.set(AFTER_WINS, afterWins)
        entityData.set(PLAYERS, encodePlayers(players))
        enqueueSettlementSounds(startGameTime)
    }

    override fun pages(): List<SettlementPage> = pages(hasInformationPhase, durationTicks(players))

    override fun bringForward(ticks: Long) {
        check(!level().isClientSide) { "Settlement panels must be brought forward by the server" }
        entityData.set(START_GAME_TIME, startGameTime - ticks)
        entityData.set(END_GAME_TIME, endGameTime - ticks)
        bringQueueForward(ticks)
    }

    /**
     * 取得含 tick delta 的相對演出時間。
     *
     * @param tickDelta 本 tick 的部分經過時間。
     */
    override fun elapsedTicks(tickDelta: Float): Double = level().gameTime + tickDelta.toDouble() - startGameTime

    /**
     * 排行榜上要播名次落定效果的玩家，見 [SettlementRankSettling]。
     *
     * @return 要播落定效果的玩家。
     */
    fun settledPlayers(): Set<ExhaustiveDrawSettlementPlayerSnapshot> = SettlementRankSettling.settledRows(
        rows = players,
        previousScore = ExhaustiveDrawSettlementPlayerSnapshot::previousScore,
        currentScore = ExhaustiveDrawSettlementPlayerSnapshot::currentScore,
        previousRank = ExhaustiveDrawSettlementPlayerSnapshot::previousRank,
        currentRank = ExhaustiveDrawSettlementPlayerSnapshot::currentRank,
    )

    override fun canBeCollidedWith(): Boolean = false

    override fun isPushable(): Boolean = false

    override fun isPickable(): Boolean = false

    override fun tick() {
        super.tick()
        if (level().isClientSide) return
        if (endGameTime - startGameTime != durationTicks(players)) {
            discard()
            return
        }
        if (endGameTime > startGameTime && level().gameTime >= endGameTime) discard()
    }

    /**
     * 依揭示時間一次建立全部可持久化聲音 cue。
     *
     * @param startGameTime 此舞台的絕對開始時間。
     */
    private fun enqueueSettlementSounds(startGameTime: Long) {
        val sounds = buildList {
            informationPlayers().indices.forEach { index ->
                add(
                    element = soundStep(
                        gameTime = startGameTime + informationRowRevealTick(index),
                        soundId = SettlementSounds.DETAIL_REVEAL,
                        volume = SettlementPresentationSoundSpec.DETAIL_VOLUME,
                        pitch = SettlementPresentationSoundSpec.DETAIL_BASE_PITCH +
                            index * SettlementPresentationSoundSpec.DETAIL_PITCH_STEP,
                    ),
                )
            }
            players.indices.forEach { index ->
                add(
                    element = soundStep(
                        gameTime = startGameTime + rowRevealTick(index, hasInformationPhase),
                        soundId = SettlementSounds.DETAIL_REVEAL,
                        volume = SettlementPresentationSoundSpec.ROW_VOLUME,
                        pitch = SettlementPresentationSoundSpec.ROW_BASE_PITCH +
                            index * SettlementPresentationSoundSpec.ROW_PITCH_STEP,
                    ),
                )
            }
            if (settledPlayers().isNotEmpty()) {
                add(
                    element = soundStep(
                        gameTime = startGameTime + rankingSettledSoundTick(hasInformationPhase),
                        soundId = SettlementSounds.RANKING_SETTLED,
                        volume = SettlementPresentationSoundSpec.RANKING_SETTLED_VOLUME,
                        pitch = SettlementPresentationSoundSpec.RANKING_SETTLED_PITCH,
                    ),
                )
            }
        }
        enqueueAll(sounds)
    }

    /**
     * 建立使用結算 presentation 共用寬限的聲音 cue。
     *
     * @param gameTime 聲音預定播放的絕對遊戲時間。
     * @param soundId 聲音事件的完整 ID。
     * @param volume 聲音音量。
     * @param pitch 聲音音高。
     * @return 含播放時間及過期時間的聲音動畫步驟。
     */
    private fun soundStep(gameTime: Long, soundId: String, volume: Float, pitch: Float): AnimationStep.PlaySound = AnimationStep.PlaySound(
        soundId = soundId,
        volume = volume,
        pitch = pitch,
        playAtGameTime = gameTime,
        expiresAtGameTime = gameTime + SettlementPresentationSoundSpec.EVENT_GRACE_TICKS,
    )

    /** 取得第一階段實際顯示的玩家，必須與 client renderer 的公開資訊篩選條件一致。 */
    private fun informationPlayers(): List<ExhaustiveDrawSettlementPlayerSnapshot> = players.filter { player ->
        player.waitingTileAssetKeys.isNotEmpty()
    }

    /**
     * 截止時間是演出的結束時間。結束時間不晚於開始時間時為 null，實體移除。
     *
     * @return 截止時間（不含）。
     */
    override fun presentationDeadlineGameTime(): Long? = endGameTime.takeIf { it > startGameTime }

    override fun definePresentationData(data: SyncedDataDefiner) {
        data.define(TABLE_ID, "")
        data.define(START_GAME_TIME, 0L)
        data.define(END_GAME_TIME, 0L)
        data.define(REASON_ID, "")
        data.define(AFTER_WINS, false)
        data.define(PLAYERS, "")
    }

    override fun readAdditionalSaveData(nbt: CompoundTag) {
        readPresentation(nbt)
        entityData.set(TABLE_ID, ManagedTableNbt.read(nbt)?.toString().orEmpty())
        entityData.set(START_GAME_TIME, nbt.getLong(NBT_START_GAME_TIME))
        entityData.set(END_GAME_TIME, nbt.getLong(NBT_END_GAME_TIME))
        entityData.set(REASON_ID, nbt.getString(NBT_REASON_ID))
        entityData.set(AFTER_WINS, nbt.getBoolean(NBT_AFTER_WINS))
        entityData.set(PLAYERS, nbt.getString(NBT_PLAYERS))
        readAnimationQueueFromNbt(nbt)
    }

    override fun addAdditionalSaveData(nbt: CompoundTag) {
        writePresentation(nbt)
        ManagedTableNbt.write(nbt, managedTableId)
        nbt.putLong(NBT_START_GAME_TIME, startGameTime)
        nbt.putLong(NBT_END_GAME_TIME, endGameTime)
        nbt.putString(NBT_REASON_ID, reasonId)
        nbt.putBoolean(NBT_AFTER_WINS, afterWins)
        nbt.putString(NBT_PLAYERS, entityData[PLAYERS])
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 含等待牌時的完整雙階段展示時間，包含排行落定後 1.5 秒的額外觀看時間。 */
        const val DURATION_TICKS: Long = 240L

        /** 沒有等待牌時跳過公開資訊階段的展示時間，仍保留相同的額外觀看時間。 */
        const val RANKING_ONLY_DURATION_TICKS: Long = 180L

        /** 視錐剔除與追蹤使用的非零寬度。 */
        const val WIDTH: Float = 4.0f

        /** 視錐剔除與追蹤使用的非零高度。 */
        const val HEIGHT: Float = 3.0f

        private const val FIELD_SEPARATOR = '\u001f'
        private const val ROW_SEPARATOR = '\u001e'
        private const val LIST_SEPARATOR = '\u001d'
        private const val PAIR_SEPARATOR = '\u001c'
        private const val NBT_START_GAME_TIME = "StartGameTime"
        private const val NBT_END_GAME_TIME = "EndGameTime"
        private const val NBT_REASON_ID = "ReasonId"
        private const val NBT_AFTER_WINS = "AfterWins"
        private const val NBT_PLAYERS = "Players"
        private const val INFORMATION_ROW_REVEAL_START_TICK = 40L
        private const val INFORMATION_ROW_REVEAL_INTERVAL_TICKS = 6L
        private const val ROW_REVEAL_INTERVAL_TICKS = 4L
        private const val RANKING_SETTLED_SOUND_TICK = 170L
        private const val RANKING_ONLY_SETTLED_SOUND_TICK = 110L

        /**
         * 依是否有公開等待牌決定舞台總長度，據此保留或略過等待牌資訊階段；有收付明細時再多留時間看完，見 [SettlementBreakdownTiming]。
         *
         * @param players 結算玩家快照。
         * @return 有等待牌資訊時的雙階段長度，否則為排行榜單階段長度，加上明細多留的時間。
         */
        fun durationTicks(players: List<ExhaustiveDrawSettlementPlayerSnapshot>): Long = SettlementBreakdownTiming.extraTicks(breakdownTurnOrder(players).map { it.second }) +
            if (players.any { it.waitingTileAssetKeys.isNotEmpty() }) DURATION_TICKS else RANKING_ONLY_DURATION_TICKS

        /** 聽牌頁開始出現的 tick，此時手牌正在倒下。 */
        const val INFORMATION_FADE_IN_TICK: Long = 30L

        /** 聽牌頁開始淡出的 tick。 */
        const val INFORMATION_FADE_OUT_TICK: Long = 92L

        /** 先顯示聽牌頁時，排行頁開始出現的 tick。 */
        const val RANKING_FADE_IN_TICK: Long = 100L

        /** 沒有聽牌頁時，排行頁開始出現的 tick。 */
        const val RANKING_ONLY_FADE_IN_TICK: Long = 40L

        /** 排行頁淡出的時間。 */
        const val FADE_OUT_TICKS: Long = 20L

        /**
         * 舞台的每一頁。
         *
         * @param hasInformationPhase 是否先顯示聽牌頁。
         * @param durationTicks 舞台總長度，見 [durationTicks]。
         * @return 依時間排列的每一頁。
         */
        fun pages(hasInformationPhase: Boolean, durationTicks: Long): List<SettlementPage> {
            val rankingFadeOut = durationTicks - FADE_OUT_TICKS
            if (!hasInformationPhase) return listOf(SettlementPage(index = 0, startTick = RANKING_ONLY_FADE_IN_TICK, fadeOutTick = rankingFadeOut))
            return listOf(
                SettlementPage(index = 0, startTick = INFORMATION_FADE_IN_TICK, fadeOutTick = INFORMATION_FADE_OUT_TICK),
                SettlementPage(index = 1, startTick = RANKING_FADE_IN_TICK, fadeOutTick = rankingFadeOut),
            )
        }

        /**
         * 依明細輪流展開的順序（最後名次）排列的玩家與明細行數。
         *
         * @param players 結算玩家快照。
         * @return 依最後名次排列的玩家識別碼與明細行數。
         */
        fun breakdownTurnOrder(players: List<ExhaustiveDrawSettlementPlayerSnapshot>): List<Pair<String, Int>> = players.sortedBy { it.currentRank }.map { it.playerId to it.paymentReasons.size }

        /** 舞台在桌面上方的高度。 */
        const val STAGE_HEIGHT_ABOVE_TABLE = 1.4

        /**
         * 依玩家列 index 計算逐列出現時間，renderer 與 server 音效共用。
         *
         * @param index 玩家列索引。負值按 0 計算。
         * @param hasInformationPhase 是否先顯示等待牌資訊階段。
         */
        fun rowRevealTick(index: Int, hasInformationPhase: Boolean): Long = (if (hasInformationPhase) 110L else 50L) +
            index.coerceAtLeast(0) * ROW_REVEAL_INTERVAL_TICKS

        /**
         * 依是否存在等待牌資訊決定排行落定音效時間。
         *
         * @param hasInformationPhase 是否先顯示等待牌資訊階段。
         */
        fun rankingSettledSoundTick(hasInformationPhase: Boolean): Long = if (hasInformationPhase) {
            RANKING_SETTLED_SOUND_TICK
        } else {
            RANKING_ONLY_SETTLED_SOUND_TICK
        }

        /**
         * 依公開資訊列 index 計算逐列出現時間。
         *
         * @param index 公開資訊列索引。負值按 0 計算。
         */
        fun informationRowRevealTick(index: Int): Long = INFORMATION_ROW_REVEAL_START_TICK +
            index.coerceAtLeast(0) * INFORMATION_ROW_REVEAL_INTERVAL_TICKS

        private val TABLE_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(
            ExhaustiveDrawSettlementPresentationEntity::class.java,
            EntityDataSerializers.STRING,
        )
        private val START_GAME_TIME: EntityDataAccessor<Long> = SynchedEntityData.defineId(
            ExhaustiveDrawSettlementPresentationEntity::class.java,
            EntityDataSerializers.LONG,
        )
        private val END_GAME_TIME: EntityDataAccessor<Long> = SynchedEntityData.defineId(
            ExhaustiveDrawSettlementPresentationEntity::class.java,
            EntityDataSerializers.LONG,
        )
        private val REASON_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(
            ExhaustiveDrawSettlementPresentationEntity::class.java,
            EntityDataSerializers.STRING,
        )
        private val AFTER_WINS: EntityDataAccessor<Boolean> = SynchedEntityData.defineId(
            ExhaustiveDrawSettlementPresentationEntity::class.java,
            EntityDataSerializers.BOOLEAN,
        )
        private val PLAYERS: EntityDataAccessor<String> = SynchedEntityData.defineId(
            ExhaustiveDrawSettlementPresentationEntity::class.java,
            EntityDataSerializers.STRING,
        )

        /**
         * 將全部玩家關鍵影格編碼為 tracked data 使用的分隔文字。
         *
         * @param players 要編碼的結算玩家快照。
         * @return 可同步並存檔的玩家資料字串。
         */
        private fun encodePlayers(players: List<ExhaustiveDrawSettlementPlayerSnapshot>): String = players.joinToString(ROW_SEPARATOR.toString()) { player ->
            listOf(
                player.playerId,
                player.seatIndex,
                player.wind,
                if (player.isAi) 1 else 0,
                player.previousScore,
                player.currentScore,
                player.previousRank,
                player.currentRank,
                player.statusId.orEmpty(),
                player.revealedHandTileIds.joinToString(LIST_SEPARATOR.toString()),
                player.revealedHandAssetKeys.joinToString(LIST_SEPARATOR.toString()),
                player.waitingTileAssetKeys.joinToString(LIST_SEPARATOR.toString()),
                player.paymentReasons.joinToString(LIST_SEPARATOR.toString()) { "${it.reasonId}$PAIR_SEPARATOR${it.amount}" },
            ).joinToString(FIELD_SEPARATOR.toString())
        }

        /**
         * 解碼玩家資料字串，略過欄位數量或必要數值格式不符的列。
         *
         * @param encoded tracked data 中保存的玩家資料字串。
         * @return 可還原的玩家關鍵影格。
         */
        private fun decodePlayers(encoded: String): List<ExhaustiveDrawSettlementPlayerSnapshot> = encoded
            .split(ROW_SEPARATOR)
            .mapNotNull { row ->
                val fields = row.split(FIELD_SEPARATOR)
                if (fields.size != 13) return@mapNotNull null
                ExhaustiveDrawSettlementPlayerSnapshot(
                    playerId = fields[0],
                    seatIndex = fields[1].toIntOrNull() ?: return@mapNotNull null,
                    wind = fields[2],
                    isAi = fields[3] == "1",
                    previousScore = fields[4].toIntOrNull() ?: return@mapNotNull null,
                    currentScore = fields[5].toIntOrNull() ?: return@mapNotNull null,
                    previousRank = fields[6].toIntOrNull() ?: return@mapNotNull null,
                    currentRank = fields[7].toIntOrNull() ?: return@mapNotNull null,
                    statusId = fields[8].ifBlank { null },
                    revealedHandTileIds = fields[9].takeIf(String::isNotBlank)?.split(LIST_SEPARATOR).orEmpty(),
                    revealedHandAssetKeys = fields[10].takeIf(String::isNotBlank)?.split(LIST_SEPARATOR).orEmpty(),
                    waitingTileAssetKeys = fields[11].takeIf(String::isNotBlank)?.split(LIST_SEPARATOR).orEmpty(),
                    paymentReasons = fields[12].takeIf(String::isNotBlank)?.split(LIST_SEPARATOR).orEmpty().map { entry ->
                        val (reasonId, amount) = entry.split(PAIR_SEPARATOR).takeIf { it.size == 2 } ?: return@mapNotNull null
                        SettlementPaymentReasonSnapshot(reasonId, amount.toIntOrNull() ?: return@mapNotNull null)
                    },
                )
            }
    }
}
