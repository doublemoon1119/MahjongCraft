package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.HiddenDebugHitboxEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementRevealTimeline
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 持久化胡牌詳情與最終排行的世界舞台。
 *
 * @param type 和牌結算實體種類。
 * @param world 實體所屬世界。
 */
class WinSettlementPresentationEntity(
    type: EntityType<out WinSettlementPresentationEntity>,
    world: Level,
) : TablePresentationEntity(type, world),
    HiddenDebugHitboxEntity,
    PagedSettlementPanel {
    /** 所屬麻將桌。資料未設定或損壞時為 `null`。 */
    override val managedTableId: Uuid? get() = entityData[TABLE_ID].takeIf(String::isNotBlank)?.let { parseCanonicalUuidOrNull(it) }

    /** 舞台開始的絕對遊戲時間。 */
    override val startGameTime: Long get() = entityData[START_GAME_TIME]

    /** 舞台結束的絕對遊戲時間。 */
    override val endGameTime: Long get() = entityData[END_GAME_TIME]

    /** 本次結算的結果識別碼。 */
    val outcomeId: String get() = entityData[OUTCOME_ID]

    /** 決定結算版面的模板 key。 */
    val templateKey: String get() = entityData[TEMPLATE_KEY]

    /** 本次和牌是否為自摸。 */
    val isTsumo: Boolean get() = entityData[IS_TSUMO]

    /** 這次和牌動作在本規則的名稱 translation key。 */
    val winActionLabelKey: String get() = entityData[WIN_ACTION_LABEL_KEY]

    /** 贏家詳情快照。精簡中途胡牌演出可為空。 */
    val winners: List<WinSettlementWinnerSnapshot> get() = decodeWinners(entityData[WINNERS])

    /** 第一位贏家在依序列出的贏家中的順序，從 1 開始，見 `WinSettlementPresentationRequest.firstWinnerPosition`。 */
    val firstWinnerPosition: Int get() = entityData[FIRST_WINNER_POSITION]

    /** 依序列出的贏家總數，見 `WinSettlementPresentationRequest.winnerTotal`。 */
    val winnerTotal: Int get() = entityData[WINNER_TOTAL]

    /** 結算前後的玩家分數與排行快照。 */
    val rankings: List<WinSettlementRankingSnapshot> get() = WinSettlementRankingCodec.decode(entityData[RANKINGS])

    /** 模板指定的贏家詳情揭示節奏。 */
    val revealTiming: WinSettlementRevealTimingSnapshot get() = decodeRevealTiming(entityData[REVEAL_TIMING])

    /** 覆蓋預設贏家詳情音效的自訂 cue。空集合時使用預設 cue。 */
    val customSoundCues: List<WinSettlementSoundCueSnapshot> get() = decodeSoundCues(entityData[CUSTOM_SOUND_CUES])

    init {
        setNoGravity(true)
    }

    /**
     * 只列分數變化的小面板：沒有贏家段（見 `WinSettlementPresentationRequest.includesWinnerDetails` 為 false），例如中途胡牌。
     * 只列分數有變的玩家的頭像、名稱與分數變化，沒有標題、名次與排序動畫，顯示 [COMPACT_DURATION_TICKS]。
     */
    val isCompact: Boolean get() = winners.isEmpty()

    /**
     * 設定這面結算面板的完整內容。
     *
     * [winners] 與 [rankings] 不可同時為空：
     * - [winners] 為空時是只列分數變化的小面板，見 [isCompact]。
     * - [rankings] 為空時只列贏家詳情，例如本局結束時較早的胡牌，分數排行由最後一面合計。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param startGameTime 舞台開始的絕對遊戲時間。
     * @param outcomeId 和牌結果識別碼。
     * @param templateKey 結算呈現模板 key。
     * @param isTsumo 本次是否為自摸。
     * @param winActionLabelKey 這次和牌動作在本規則的名稱 translation key。
     * @param winners 贏家詳情快照。可為空。
     * @param rankings 結算前後分數及排行。可為空。
     * @param revealTiming 贏家詳情揭示節奏。
     * @param customSoundCues 自訂音效 cue。空集合時使用內建 cue。
     * @param firstWinnerPosition 第一位贏家在依序列出的贏家中的順序，從 1 開始。
     * @param winnerTotal 依序列出的贏家總數。
     */
    fun configure(
        tableId: Uuid,
        startGameTime: Long,
        outcomeId: String,
        templateKey: String,
        isTsumo: Boolean,
        winActionLabelKey: String,
        winners: List<WinSettlementWinnerSnapshot>,
        rankings: List<WinSettlementRankingSnapshot>,
        revealTiming: WinSettlementRevealTimingSnapshot,
        customSoundCues: List<WinSettlementSoundCueSnapshot>,
        firstWinnerPosition: Int,
        winnerTotal: Int,
    ) {
        check(!level().isClientSide)
        require(winners.isNotEmpty() || rankings.isNotEmpty()) { "A settlement panel must show the winners or the score changes" }
        entityData.set(TABLE_ID, tableId.toString())
        entityData.set(START_GAME_TIME, startGameTime)
        entityData.set(REVEAL_TIMING, encodeRevealTiming(revealTiming))
        entityData.set(CUSTOM_SOUND_CUES, encodeSoundCues(customSoundCues))
        val duration = durationTicks(winners, revealTiming, scoreRevealDelayTicks(layoutOf(templateKey)), breakdownLineCounts(rankings), rankings.isNotEmpty())
        entityData.set(END_GAME_TIME, startGameTime + duration)
        entityData.set(OUTCOME_ID, outcomeId)
        entityData.set(TEMPLATE_KEY, templateKey)
        entityData.set(IS_TSUMO, isTsumo)
        entityData.set(WIN_ACTION_LABEL_KEY, winActionLabelKey)
        entityData.set(WINNERS, encodeWinners(winners))
        entityData.set(FIRST_WINNER_POSITION, firstWinnerPosition)
        entityData.set(WINNER_TOTAL, winnerTotal)
        entityData.set(RANKINGS, WinSettlementRankingCodec.encode(rankings))
        enqueueSettlementSounds(startGameTime)
    }

    /**
     * 讓小面板最晚在 [gameTime] 結束，交給接著出現的面板。[gameTime] 已過時下一個 tick 移除；不是小面板時不變。
     *
     * @param gameTime 下一面板開始的絕對遊戲時間。
     */
    fun endCompactBy(gameTime: Long) {
        check(!level().isClientSide)
        if (!isCompact || gameTime >= endGameTime) return
        entityData.set(END_GAME_TIME, maxOf(gameTime, startGameTime + 1))
    }

    override fun pages(): List<SettlementPage> {
        if (isCompact) return emptyList()
        val details = winners.mapIndexed { index, winner ->
            val start = winnerStartTick(index)
            SettlementPage(index = index, startTick = start, fadeOutTick = start + winnerDurationTicks(winner) - TRANSITION_TICKS)
        }
        if (rankings.isEmpty()) return details
        val start = rankingStartTick()
        return details + SettlementPage(index = details.size, startTick = start, fadeOutTick = start + rankingTicks())
    }

    override fun bringForward(ticks: Long) {
        check(!level().isClientSide) { "Settlement panels must be brought forward by the server" }
        entityData.set(START_GAME_TIME, startGameTime - ticks)
        entityData.set(END_GAME_TIME, endGameTime - ticks)
        bringQueueForward(ticks)
    }

    /**
     * 取得含 partial tick 的相對演出時間。
     *
     * @param tickDelta 本 tick 的部分經過時間。
     * @return 從舞台開始起算、包含部分 tick 的相對時間。
     */
    override fun elapsedTicks(tickDelta: Float): Double = level().gameTime + tickDelta.toDouble() - startGameTime

    /**
     * 排行榜上要播名次落定效果的列，見 [SettlementRankSettling]。
     *
     * @return 要播落定效果的列。
     */
    fun settledRankings(): Set<WinSettlementRankingSnapshot> = SettlementRankSettling.settledRows(
        rows = rankings,
        previousScore = WinSettlementRankingSnapshot::previousScore,
        currentScore = WinSettlementRankingSnapshot::currentScore,
        previousRank = WinSettlementRankingSnapshot::previousRank,
        currentRank = WinSettlementRankingSnapshot::currentRank,
    )

    /**
     * 取得指定贏家在目前揭示序列中的開始 tick。
     *
     * @param index 贏家序列索引。
     * @return 該贏家揭示段落開始的相對 tick。
     */
    fun winnerStartTick(index: Int): Long = winners.take(index).sumOf(::winnerDurationTicks)

    /**
     * 計算贏家詳情全部結束、排行榜開始的相對 tick。
     *
     * @return 排行榜揭示段落的開始 tick。
     */
    fun rankingStartTick(): Long = winners.sumOf(::winnerDurationTicks)

    /**
     * 排行榜段落在排行榜時間軸上的長度，不含淡出：有收付明細時多留時間讓玩家看完，見 [SettlementBreakdownTiming]。
     *
     * @return 排行榜段落的 tick 數。
     */
    fun rankingTicks(): Long = rankingTicks(breakdownLineCounts(rankings))

    /**
     * 排行落定的相對 tick（從舞台開始起算）。
     *
     * @return 排行落定的相對 tick。
     */
    fun rankingSettledTick(): Long = rankingStartTick() + RANKING_SETTLED_SOUND_TICKS

    /**
     * 依目前揭示節奏與模板版面計算贏家段長度。
     *
     * @param winner 贏家快照。
     * @return 該贏家詳情揭示段落所需的 tick 數。
     */
    fun winnerDurationTicks(winner: WinSettlementWinnerSnapshot): Long = winnerDurationTicks(winner, revealTiming, scoreRevealDelayTicks(layoutOf(templateKey)))

    /** 在結算演出到達結束時間後由伺服器移除此實體。 */
    override fun tick() {
        super.tick()
        if (level().isClientSide) return
        if (endGameTime > startGameTime && level().gameTime >= endGameTime) discard()
    }

    /**
     * 將贏家詳情、自訂 cue 與排行聲音統一排入可持久化動畫佇列。
     *
     * @param startGameTime 舞台開始的絕對遊戲時間。
     */
    private fun enqueueSettlementSounds(startGameTime: Long) {
        val cues = when {
            isCompact -> listOf(compactSoundCue())
            customSoundCues.isNotEmpty() -> customSoundCues + rankingSoundCues()
            else -> defaultWinnerSoundCues() + rankingSoundCues()
        }
        enqueueAll(cues.map { cue -> cue.toAnimationStep(startGameTime) })
    }

    /**
     * 小面板出現時的一聲提示。
     *
     * @return 淡入時播放的音效 cue。
     */
    private fun compactSoundCue(): WinSettlementSoundCueSnapshot = WinSettlementSoundCueSnapshot(
        eventTick = 0L,
        soundId = SettlementSounds.DETAIL_REVEAL,
        volume = SettlementPresentationSoundSpec.ROW_VOLUME,
        pitch = SettlementPresentationSoundSpec.ROW_BASE_PITCH,
    )

    /**
     * 建立沒有自訂聲音模板時的既有贏家詳情聲音。
     *
     * @return 依贏家詳情與分數揭示時間產生的預設音效 cue。
     */
    private fun defaultWinnerSoundCues(): List<WinSettlementSoundCueSnapshot> = buildList {
        winners.forEachIndexed { winnerIndex, winner ->
            val winnerStart = winnerStartTick(winnerIndex)
            val entries = winner.details.filter { it.type == DETAIL_ENTRIES }.sumOf { it.values.size / ENTRY_VALUE_COUNT }
            val layout = layoutOf(templateKey)
            val afterEntriesTick = winnerStart + revealTiming.initialFadeTicks + entries * revealTiming.entryStaggerTicks
            // 役種每一條出現時響一聲；版面上排在逐條揭示之後的每一行（例如翻符）出現時也各響一聲，音高接續往上。
            val entryBeatTicks = List(entries) { entryIndex ->
                winnerStart + revealTiming.initialFadeTicks + entryIndex * revealTiming.entryStaggerTicks
            }
            val lineBeatTicks = layout
                ?.let { WinSettlementRevealTimeline.lineRevealDelaysTicks(it, winner.presentFieldIds) }
                .orEmpty()
                .map { delay -> afterEntriesTick + delay }
            (entryBeatTicks + lineBeatTicks).forEachIndexed { beatIndex, eventTick ->
                add(
                    element = WinSettlementSoundCueSnapshot(
                        eventTick = eventTick,
                        soundId = SettlementSounds.DETAIL_REVEAL,
                        volume = SettlementPresentationSoundSpec.DETAIL_VOLUME,
                        pitch = (
                            SettlementPresentationSoundSpec.DETAIL_BASE_PITCH +
                                beatIndex * SettlementPresentationSoundSpec.DETAIL_PITCH_STEP
                            ).coerceAtMost(1.55f),
                    ),
                )
            }
            val scoreTick = afterEntriesTick + scoreRevealDelayTicks(layout)
            SettlementPresentationSoundSpec.TOTAL_SCORE_MELODY_PITCHES.forEachIndexed { noteIndex, pitch ->
                add(
                    element = WinSettlementSoundCueSnapshot(
                        eventTick = scoreTick + noteIndex * SettlementPresentationSoundSpec.TOTAL_SCORE_MELODY_INTERVAL_TICKS,
                        soundId = SettlementSounds.DETAIL_REVEAL,
                        volume = SettlementPresentationSoundSpec.TOTAL_SCORE_VOLUME,
                        pitch = pitch,
                    ),
                )
            }
        }
    }

    /**
     * 建立分數排行逐列揭示及排行落定聲音。
     *
     * @return 每列揭示 cue，以及排名有變動時的落定 cue。
     */
    private fun rankingSoundCues(): List<WinSettlementSoundCueSnapshot> = buildList {
        val rankingStart = rankingStartTick()
        rankings.indices.forEach { rowIndex ->
            add(
                element = WinSettlementSoundCueSnapshot(
                    eventTick = rankingStart + RANKING_ROW_START_TICKS + rowIndex * RANKING_ROW_STAGGER_TICKS,
                    soundId = SettlementSounds.DETAIL_REVEAL,
                    volume = SettlementPresentationSoundSpec.ROW_VOLUME,
                    pitch = SettlementPresentationSoundSpec.ROW_BASE_PITCH +
                        rowIndex * SettlementPresentationSoundSpec.ROW_PITCH_STEP,
                ),
            )
        }
        if (settledRankings().isNotEmpty()) {
            add(
                element = WinSettlementSoundCueSnapshot(
                    eventTick = rankingSettledTick(),
                    soundId = SettlementSounds.RANKING_SETTLED,
                    volume = SettlementPresentationSoundSpec.RANKING_SETTLED_VOLUME,
                    pitch = SettlementPresentationSoundSpec.RANKING_SETTLED_PITCH,
                ),
            )
        }
    }

    /**
     * 將相對 presentation 時間的聲音 cue 轉為絕對動畫 step。
     *
     * @param startGameTime 舞台開始的絕對遊戲時間。
     * @return 具有絕對播放與到期時間的音效動畫步驟。
     */
    private fun WinSettlementSoundCueSnapshot.toAnimationStep(startGameTime: Long): AnimationStep.PlaySound {
        val playAtGameTime = startGameTime + eventTick
        return AnimationStep.PlaySound(
            soundId = soundId,
            volume = volume,
            pitch = pitch,
            playAtGameTime = playAtGameTime,
            expiresAtGameTime = playAtGameTime + SettlementPresentationSoundSpec.EVENT_GRACE_TICKS,
        )
    }

    /** 結算舞台不提供碰撞。 */
    override fun canBeCollidedWith() = false

    /** 結算舞台不參與推擠。 */
    override fun isPushable() = false

    /** 結算舞台不能被選取。 */
    override fun isPickable() = false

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
        data.define(OUTCOME_ID, "")
        data.define(TEMPLATE_KEY, "")
        data.define(IS_TSUMO, false)
        data.define(WIN_ACTION_LABEL_KEY, "")
        data.define(WINNERS, "")
        data.define(FIRST_WINNER_POSITION, 1)
        data.define(WINNER_TOTAL, 1)
        data.define(RANKINGS, "")
        data.define(REVEAL_TIMING, "")
        data.define(CUSTOM_SOUND_CUES, "")
    }

    /**
     * 從 NBT 還原結算舞台追蹤資料與動畫佇列。
     *
     * @param nbt 儲存此實體資料的 NBT 複合標籤。
     */
    override fun readAdditionalSaveData(nbt: CompoundTag) {
        readPresentation(nbt)
        entityData.set(TABLE_ID, ManagedTableNbt.read(nbt)?.toString().orEmpty())
        entityData.set(START_GAME_TIME, nbt.getLong(NBT_KEY_START_GAME_TIME))
        entityData.set(END_GAME_TIME, nbt.getLong(NBT_KEY_END_GAME_TIME))
        entityData.set(OUTCOME_ID, nbt.getString(NBT_KEY_OUTCOME_ID))
        entityData.set(TEMPLATE_KEY, nbt.getString(NBT_KEY_TEMPLATE_KEY))
        entityData.set(IS_TSUMO, nbt.getBoolean(NBT_KEY_IS_TSUMO))
        entityData.set(WIN_ACTION_LABEL_KEY, nbt.getString(NBT_KEY_WIN_ACTION_LABEL_KEY))
        entityData.set(WINNERS, nbt.getString(NBT_KEY_WINNERS))
        entityData.set(FIRST_WINNER_POSITION, nbt.getInt(NBT_KEY_FIRST_WINNER_POSITION))
        entityData.set(WINNER_TOTAL, nbt.getInt(NBT_KEY_WINNER_TOTAL))
        entityData.set(RANKINGS, nbt.getString(NBT_KEY_RANKINGS))
        entityData.set(REVEAL_TIMING, nbt.getString(NBT_KEY_REVEAL_TIMING))
        entityData.set(CUSTOM_SOUND_CUES, nbt.getString(NBT_KEY_CUSTOM_SOUND_CUES))
        readAnimationQueueFromNbt(nbt)
    }

    /**
     * 將結算舞台追蹤資料與動畫佇列寫入 NBT。
     *
     * @param nbt 接收此實體資料的 NBT 複合標籤。
     */
    override fun addAdditionalSaveData(nbt: CompoundTag) {
        writePresentation(nbt)
        ManagedTableNbt.write(nbt, managedTableId)
        nbt.putLong(NBT_KEY_START_GAME_TIME, startGameTime)
        nbt.putLong(NBT_KEY_END_GAME_TIME, endGameTime)
        nbt.putString(NBT_KEY_OUTCOME_ID, outcomeId)
        nbt.putString(NBT_KEY_TEMPLATE_KEY, templateKey)
        nbt.putBoolean(NBT_KEY_IS_TSUMO, isTsumo)
        nbt.putString(NBT_KEY_WIN_ACTION_LABEL_KEY, winActionLabelKey)
        nbt.putString(NBT_KEY_WINNERS, entityData[WINNERS])
        nbt.putInt(NBT_KEY_FIRST_WINNER_POSITION, firstWinnerPosition)
        nbt.putInt(NBT_KEY_WINNER_TOTAL, winnerTotal)
        nbt.putString(NBT_KEY_RANKINGS, entityData[RANKINGS])
        nbt.putString(NBT_KEY_REVEAL_TIMING, entityData[REVEAL_TIMING])
        nbt.putString(NBT_KEY_CUSTOM_SOUND_CUES, entityData[CUSTOM_SOUND_CUES])
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 已編碼的規則音效時序的固定保存鍵。 */
        private const val NBT_KEY_CUSTOM_SOUND_CUES = "CustomSoundCues"

        /** 結算舞台結束時間的固定保存鍵。 */
        private const val NBT_KEY_END_GAME_TIME = "EndGameTime"

        /** 第一位贏家順序的固定保存鍵。 */
        private const val NBT_KEY_FIRST_WINNER_POSITION = "FirstWinnerPosition"

        /** 贏家總數的固定保存鍵。 */
        private const val NBT_KEY_WINNER_TOTAL = "WinnerTotal"

        /** 是否為自摸的固定保存鍵。 */
        private const val NBT_KEY_IS_TSUMO = "IsTsumo"

        /** 和牌動作名稱的世界存檔 key。 */
        private const val NBT_KEY_WIN_ACTION_LABEL_KEY = "WinActionLabelKey"

        /** 本局結果識別碼的固定保存鍵。 */
        private const val NBT_KEY_OUTCOME_ID = "OutcomeId"

        /** 已編碼的排行榜資料的固定保存鍵。 */
        private const val NBT_KEY_RANKINGS = "Rankings"

        /** 已編碼的揭示時序的固定保存鍵。 */
        private const val NBT_KEY_REVEAL_TIMING = "RevealTiming"

        /** 結算舞台開始時間的固定保存鍵。 */
        private const val NBT_KEY_START_GAME_TIME = "StartGameTime"

        /** 結算模板識別碼的固定保存鍵。 */
        private const val NBT_KEY_TEMPLATE_KEY = "TemplateKey"

        /** 已編碼的和牌者資料的固定保存鍵。 */
        private const val NBT_KEY_WINNERS = "Winners"

        /** 結算舞台的非零寬度。 */
        const val WIDTH = 6f

        /** 結算舞台的非零高度。 */
        const val HEIGHT = 4f

        /** 揭示序列開始時的淡入 tick 數。 */
        const val INITIAL_FADE_TICKS = 16L

        /** 相鄰詳情條目揭示的間隔 tick 數。 */
        const val ENTRY_STAGGER_TICKS = 8L

        /** 分數揭示動畫的 tick 數。 */
        const val SCORE_REVEAL_TICKS = 18L

        /** 分數揭示後保留畫面的 tick 數。 */
        const val READING_TICKS = 60L

        /** 贏家段落與排行榜段落間的轉場 tick 數。 */
        const val TRANSITION_TICKS = 12L

        /** 沒有收付明細時排行榜段落的 tick 數。 */
        const val RANKING_TICKS = 150L

        /** 舞台結束前的淡出 tick 數。 */
        const val FADE_OUT_TICKS = 18L

        /** 小面板顯示的總長度，含淡入與淡出。 */
        const val COMPACT_DURATION_TICKS = 60L

        /** 小面板淡入的 tick 數。 */
        const val COMPACT_FADE_IN_TICKS = 6L

        /** 小面板淡出的 tick 數。 */
        const val COMPACT_FADE_OUT_TICKS = 10L

        /** 第一列排行揭示相對排行榜開始的延遲 tick 數。 */
        const val RANKING_ROW_START_TICKS = 14L

        /** 相鄰排行列揭示的間隔 tick 數。 */
        const val RANKING_ROW_STAGGER_TICKS = 7L

        /** 排行落定音效相對排行榜開始的延遲 tick 數。 */
        const val RANKING_SETTLED_SOUND_TICKS = 83L

        /** 詳情欄位使用文字呈現時的型別識別碼。 */
        const val DETAIL_TEXT = "T"

        /** 詳情欄位使用牌列呈現時的型別識別碼。 */
        const val DETAIL_TILES = "L"

        /** 詳情欄位使用逐項條目呈現時的型別識別碼。 */
        const val DETAIL_ENTRIES = "E"

        /** 每個條目在快照中的欄位數：名稱、右側文字、右側 key、右側參數、顯示樣式名稱、名稱參數。 */
        const val ENTRY_VALUE_COUNT = 6

        /** 結算快照一般欄位的分隔字元。 */
        private const val F = '\u001f'

        /** 贏家、音效列之間的分隔字元。 */
        private const val R = '\u001e'

        /** 同一牌列中的牌面 key 分隔字元。 */
        private const val L = '\u001d'

        /** 同一贏家中的副露或詳情項目分隔字元。 */
        private const val G = '\u001c'

        /**
         * 一位贏家的段落長度。
         *
         * @param winner 贏家詳情快照。
         * @param timing 贏家詳情揭示時間設定。
         * @param scoreRevealDelayTicks 分數在逐條揭示結束後多久出現，由模板的版面決定，見 [scoreRevealDelayTicks]。
         * @return 包含條目、分數揭示、閱讀與轉場的 tick 數。
         */
        fun winnerDurationTicks(
            winner: WinSettlementWinnerSnapshot,
            timing: WinSettlementRevealTimingSnapshot,
            scoreRevealDelayTicks: Long,
        ): Long {
            val entries = winner.details.filter { it.type == DETAIL_ENTRIES }.sumOf { it.values.size / ENTRY_VALUE_COUNT }
            return timing.initialFadeTicks + entries * timing.entryStaggerTicks +
                scoreRevealDelayTicks + timing.scoreRevealTicks + timing.readingTicks + TRANSITION_TICKS
        }

        /**
         * 計算整面面板的長度。[scoreRevealDelayTicks] 同 [winnerDurationTicks]。沒有贏家段的小面板固定為 [COMPACT_DURATION_TICKS]，
         * 沒有排行時在最後一位贏家段結束。
         *
         * @param winners 依揭示順序排列的贏家快照。可為空。
         * @param timing 贏家詳情揭示時間設定。
         * @param scoreRevealDelayTicks 模板版面決定的分數揭示延遲 tick 數。
         * @param breakdownLineCounts 每位玩家的收付明細行數，見 [breakdownLineCounts]。
         * @param hasRanking 是否顯示排行。
         * @return 所有贏家段落、排行榜與淡出所需的總 tick 數。
         */
        fun durationTicks(
            winners: List<WinSettlementWinnerSnapshot>,
            timing: WinSettlementRevealTimingSnapshot,
            scoreRevealDelayTicks: Long,
            breakdownLineCounts: List<Int>,
            hasRanking: Boolean,
        ): Long = when {
            winners.isEmpty() -> COMPACT_DURATION_TICKS
            !hasRanking -> winners.sumOf { winnerDurationTicks(it, timing, scoreRevealDelayTicks) }
            else -> winners.sumOf { winnerDurationTicks(it, timing, scoreRevealDelayTicks) } + rankingTicks(breakdownLineCounts) + FADE_OUT_TICKS
        }

        /**
         * 排行榜段落在排行榜時間軸上的長度，不含淡出。
         *
         * @param breakdownLineCounts 每位玩家的收付明細行數。
         * @return [RANKING_TICKS] 加上明細輪流展開的時間。
         */
        fun rankingTicks(breakdownLineCounts: List<Int>): Long = RANKING_TICKS + SettlementBreakdownTiming.extraTicks(breakdownLineCounts)

        /**
         * 依明細輪流展開的順序（最後名次）排列的玩家與明細行數。
         *
         * @param rankings 排名快照。
         * @return 依最後名次排列的玩家識別碼與明細行數。
         */
        fun breakdownTurnOrder(rankings: List<WinSettlementRankingSnapshot>): List<Pair<String, Int>> = rankings.sortedBy { it.currentRank }.map { it.playerId to it.paymentReasons.size }

        /**
         * 每位玩家的收付明細行數，依明細輪流展開的順序排列。
         *
         * @param rankings 排名快照。
         * @return 明細行數。
         */
        fun breakdownLineCounts(rankings: List<WinSettlementRankingSnapshot>): List<Int> = breakdownTurnOrder(rankings).map { it.second }

        /** 舞台在桌面上方的高度。 */
        const val STAGE_HEIGHT_ABOVE_TABLE = 1.6

        /**
         * 計算分數在逐條揭示結束後的延遲。找不到模板時視為 0，逐條揭示一結束就出現。
         *
         * @param layout 結算模板版面。為 null 時使用零 tick 延遲。
         * @return 分數揭示延遲 tick 數。
         */
        fun scoreRevealDelayTicks(layout: PresentationLayout?): Long = layout?.let { WinSettlementRevealTimeline.scoreRevealDelayTicks(it).toLong() } ?: 0L

        /**
         * 依模板識別碼取得版面設計。
         *
         * @param templateKey 結算呈現模板 key。
         * @return 註冊模板的根版面。找不到模板時為 null。
         */
        fun layoutOf(templateKey: String): PresentationLayout? = GlobalContext.get().get<WinSettlementPresentationTemplateRegistry>().findTemplate(templateKey)?.root

        /** 追蹤舞台所屬麻將桌 UUID 的資料欄位。 */
        private val TABLE_ID = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 追蹤舞台開始絕對遊戲時間的資料欄位。 */
        private val START_GAME_TIME = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.LONG)

        /** 追蹤舞台結束絕對遊戲時間的資料欄位。 */
        private val END_GAME_TIME = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.LONG)

        /** 追蹤和牌結果識別碼的資料欄位。 */
        private val OUTCOME_ID = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 追蹤結算呈現模板 key 的資料欄位。 */
        private val TEMPLATE_KEY = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 追蹤本次和牌是否自摸的資料欄位。 */
        private val IS_TSUMO = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 和牌動作名稱同步欄位。 */
        private val WIN_ACTION_LABEL_KEY = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 第一位贏家順序同步欄位。 */
        private val FIRST_WINNER_POSITION = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.INT)

        /** 贏家總數同步欄位。 */
        private val WINNER_TOTAL = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.INT)

        /** 追蹤贏家詳情快照編碼字串的資料欄位。 */
        private val WINNERS = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 追蹤分數與排行快照編碼字串的資料欄位。 */
        private val RANKINGS = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 追蹤贏家詳情揭示節奏編碼字串的資料欄位。 */
        private val REVEAL_TIMING = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 追蹤覆蓋預設值的自訂音效 cue 編碼字串的資料欄位。 */
        private val CUSTOM_SOUND_CUES = SynchedEntityData.defineId(WinSettlementPresentationEntity::class.java, EntityDataSerializers.STRING)

        /**
         * 將揭示時間欄位依固定順序編成分隔字串。
         *
         * @param value 待編碼的揭示時間快照。
         * @return 包含四個時間欄位的編碼字串。
         */
        private fun encodeRevealTiming(value: WinSettlementRevealTimingSnapshot) = listOf(
            value.initialFadeTicks,
            value.entryStaggerTicks,
            value.scoreRevealTicks,
            value.readingTicks,
        ).joinToString(F.toString())

        /**
         * 解析揭示時間字串。可解析為整數的欄位數不為四時，使用內建時間預設值。
         *
         * @param encoded 待解析的揭示時間字串。
         * @return 還原的揭示時間快照或預設快照。
         */
        private fun decodeRevealTiming(encoded: String): WinSettlementRevealTimingSnapshot {
            val values = encoded.split(F).mapNotNull(String::toIntOrNull)
            return if (values.size == 4) {
                WinSettlementRevealTimingSnapshot(values[0], values[1], values[2], values[3])
            } else {
                WinSettlementRevealTimingSnapshot(INITIAL_FADE_TICKS.toInt(), ENTRY_STAGGER_TICKS.toInt(), SCORE_REVEAL_TICKS.toInt(), READING_TICKS.toInt())
            }
        }

        /**
         * 將音效 cue 快照依欄位順序編成分隔字串。
         *
         * @param values 待編碼的音效 cue 快照。
         * @return 以列分隔符串接的 cue 資料。
         */
        private fun encodeSoundCues(values: List<WinSettlementSoundCueSnapshot>) = values.joinToString(R.toString()) {
            listOf(it.eventTick, it.soundId, it.volume, it.pitch).joinToString(F.toString())
        }

        /**
         * 解析音效 cue 字串。欄位數或數值格式不符的列略過。
         *
         * @param encoded 待解析的音效 cue 字串。
         * @return 成功還原的音效 cue 清單。
         */
        private fun decodeSoundCues(encoded: String) = encoded.takeIf(String::isNotBlank)?.split(R)?.mapNotNull { row ->
            val values = row.split(F)
            if (values.size != 4) return@mapNotNull null
            WinSettlementSoundCueSnapshot(
                eventTick = values[0].toLongOrNull() ?: return@mapNotNull null,
                soundId = values[1],
                volume = values[2].toFloatOrNull() ?: return@mapNotNull null,
                pitch = values[3].toFloatOrNull() ?: return@mapNotNull null,
            )
        }.orEmpty()

        /**
         * 將贏家詳情與副露欄位依固定順序編成分隔字串。
         *
         * @param values 待編碼的贏家快照。
         * @return 以列分隔符串接的贏家資料。
         */
        private fun encodeWinners(values: List<WinSettlementWinnerSnapshot>) = values.joinToString(R.toString()) { winner ->
            listOf(
                winner.playerId,
                winner.seatIndex,
                if (winner.isAi) 1 else 0,
                winner.responsiblePlayerId.orEmpty(),
                winner.totalScore,
                winner.handAssetKeys.joinToString(L.toString()),
                winner.melds.joinToString(G.toString()) { meld ->
                    meld.assetKeys.joinToString(L.toString()) + "\u001a" + meld.faceDownIndices.joinToString(",")
                },
                winner.winningTileAssetKey,
                winner.details.joinToString(G.toString()) { detail ->
                    listOf(detail.id, detail.type, detail.values.joinToString(L.toString())).joinToString("\u001b")
                },
            ).joinToString(F.toString())
        }

        /**
         * 解析贏家快照字串。欄位數或必要數值無效的列略過，無效詳情項目不納入結果。
         *
         * @param encoded 待解析的贏家快照字串。
         * @return 成功還原的贏家快照清單。
         */
        private fun decodeWinners(encoded: String) = encoded.split(R).mapNotNull { row ->
            val f = row.split(F)
            if (f.size != 9) return@mapNotNull null
            WinSettlementWinnerSnapshot(
                playerId = f[0],
                seatIndex = f[1].toIntOrNull() ?: return@mapNotNull null,
                isAi = f[2] == "1",
                responsiblePlayerId = f[3].ifBlank { null },
                totalScore = f[4].toIntOrNull() ?: return@mapNotNull null,
                handAssetKeys = f[5].splitList(),
                melds = f[6].takeIf(String::isNotBlank)?.split(G)?.map { encodedMeld ->
                    val parts = encodedMeld.split('\u001a')
                    WinSettlementMeldSnapshot(
                        assetKeys = parts.first().splitList(),
                        faceDownIndices = parts.getOrNull(1)?.takeIf(String::isNotBlank)?.split(',')?.mapNotNull(String::toIntOrNull)?.toSet().orEmpty(),
                    )
                }.orEmpty(),
                winningTileAssetKey = f[7],
                details = f[8].takeIf(String::isNotBlank)?.split(G)?.mapNotNull { item ->
                    val parts = item.split('\u001b')
                    if (parts.size != 3) null else WinSettlementDetailSnapshot(parts[0], parts[1], parts[2].splitList())
                }.orEmpty(),
            )
        }

        /**
         * 以牌列分隔字元拆解非空欄位。空字串對應空清單。
         *
         * @return 拆解出的字串清單。
         */
        private fun String.splitList(): List<String> = takeIf(String::isNotBlank)?.split(L).orEmpty()
    }
}
