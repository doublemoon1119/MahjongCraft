package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 一幀擺放本人手牌依據的資料的來源。
 *
 * @property tableId 本人所坐的桌子。
 * @property matchId 對局快照的場次。
 * @property openingGeneration 對局快照的開局世代。
 * @property timelineMatchId 排列取自的時間軸的場次。不是取自時間軸時為 null。
 * @property timelineOpeningGeneration 排列取自的時間軸的開局世代。不是取自時間軸時為 null。
 */
internal data class AutotestSeatedProvenance(
    val tableId: Uuid,
    val matchId: Uuid,
    val openingGeneration: Long,
    val timelineMatchId: Uuid?,
    val timelineOpeningGeneration: Long?,
)

/**
 * 一張要觀察的牌在一次世界繪製開始時的情況。
 *
 * @property present 是否在用戶端世界中。
 * @property invisible 是否隱形。
 * @property animating 是否正在播共享的移動動畫。
 * @property handLayoutOverride 這一幀是否以本機手牌布局擺放。
 */
internal data class AutotestTileAtPassStart(val present: Boolean, val invisible: Boolean, val animating: Boolean, val handLayoutOverride: Boolean)

/**
 * 記錄換成新開局之後，本人的新手牌在一次完整的世界繪製中怎麼畫出，判斷是否仍以舊開局的排列、經過預設的繪製方式畫出。只在用戶端執行緒使用。
 *
 * 判斷的條件：
 *
 * - 換上的開局的排列紀錄開頭已在用戶端生效，之後才建立布局的一次世界繪製才算數；排列紀錄開頭在綁定之前到達也保留。
 * - 綁定要觀察的牌、世界與頂視的鏡頭之後才開始判斷。符合條件的繪製：開始與結束時都是綁定的世界與鏡頭、同一個擺放幀號。
 *   一次符合條件的繪製可能讓結果仍是繼續等，下一次符合條件的繪製再判斷。
 * - 一次符合條件的繪製：
 *   - 開始時有要觀察的牌以本機手牌布局擺放：失敗。
 *   - 開始時有要觀察的牌在播共享動畫：這一次不算，繼續等，例如載入的呈現還沒播完。
 *   - 要觀察的牌全部畫出時，擺放依據的來源是本人那張桌子、舊的場次與開局（快照與時間軸都是），而且每張都沒有用本機手牌布局、
 *     沒有播共享動畫：成功；否則失敗。
 *   - 有牌沒有畫出，而它在開始時就在世界中、看得見：鏡頭框住了所有要觀察的牌卻沒有畫出，是被裁掉或漏掉，失敗。
 *   - 其他情況繼續等，記下缺哪些牌與它們的情況。
 * - 陰影圖中的繪製不算。第一個成功或失敗的結果之後不再改變，也不保存每一次繪製。
 *
 * @property tableId 本人所坐的桌子。
 * @property oldMatchId 載入前的場次。
 * @property oldOpeningGeneration 載入前的開局世代。
 */
internal class AutotestHandRenderRecorder(
    private val tableId: Uuid,
    private val oldMatchId: Uuid,
    private val oldOpeningGeneration: Long,
) {
    /** 收到的其他開局的排列紀錄開頭：（場次, 開局世代）→ 收到時的擺放幀號。 */
    private val resets = mutableMapOf<Pair<Uuid, Long>, Long>()

    /** 最近一次建立布局的擺放幀號與擺放依據。 */
    private var lastSample: Pair<Long, AutotestSeatedProvenance?>? = null

    /** 綁定的觀察對象。還沒綁定時為 null。 */
    private var binding: Binding? = null

    /** 進行中的世界繪製。沒有在繪製或這次不算時為 null。 */
    private var pass: Pass? = null

    /** 目前的結果。第一個成功或失敗之後不再改變。 */
    var outcome: AutotestWaitOutcome<Long> = AutotestWaitOutcome.Pending("Not bound yet")
        private set

    /**
     * 記下一份排列紀錄開頭。只留這張桌子、舊開局以外的開局，同一開局只留第一次。
     *
     * @param layoutFrame 收到時最近一次建立布局的擺放幀號。
     * @param tableId 桌子。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     */
    fun resetApplied(layoutFrame: Long, tableId: Uuid, matchId: Uuid, openingGeneration: Long) {
        val opening = matchId to openingGeneration
        if (tableId == this.tableId && opening != oldMatchId to oldOpeningGeneration) resets.putIfAbsent(opening, layoutFrame)
    }

    /**
     * 記下一次建立的布局。
     *
     * @param layoutFrame 擺放幀號。
     * @param seated 擺放本人手牌依據的資料的來源。沒有擺放本人手牌時為 null。
     */
    fun layoutSampled(layoutFrame: Long, seated: AutotestSeatedProvenance?) {
        lastSample = layoutFrame to seated
    }

    /**
     * 綁定要觀察的牌、換上的開局、世界與鏡頭，之後的繪製開始判斷。
     *
     * @param expected 要觀察的牌實體的 UUID，不得為空。
     * @param matchId 換上的場次。
     * @param openingGeneration 換上的開局世代。
     * @param world 世界。
     * @param camera 頂視的鏡頭實體。
     * @throws IllegalArgumentException 沒有要觀察的牌時拋出。
     */
    fun bind(expected: Set<UUID>, matchId: Uuid, openingGeneration: Long, world: Any, camera: Any) {
        require(expected.isNotEmpty()) { "The hand to observe is empty" }
        binding = Binding(expected, matchId, openingGeneration, world, camera)
        if (outcome is AutotestWaitOutcome.Pending) outcome = AutotestWaitOutcome.Pending("Bound; waiting for a world pass")
    }

    /**
     * 一次世界繪製開始。
     *
     * @param layoutFrame 目前的擺放幀號。
     * @param world 目前的世界。
     * @param camera 目前的鏡頭實體。
     * @param tiles 要觀察的牌各自的情況，以綁定時給的實體 UUID 為鍵。
     */
    fun passStarted(layoutFrame: Long, world: Any?, camera: Any?, tiles: Map<UUID, AutotestTileAtPassStart>) {
        val bound = binding
        pass = if (outcome is AutotestWaitOutcome.Pending && bound != null && world === bound.world && camera === bound.camera) {
            Pass(layoutFrame, tiles)
        } else {
            null
        }
    }

    /**
     * 一張牌送出了牌面模型。
     *
     * @param layoutFrame 目前的擺放幀號。
     * @param entityId 牌實體的 UUID。
     * @param handLayoutOverride 是否以本機手牌布局畫出。
     * @param animating 是否以共享動畫畫出。
     * @param shadowPass 是否在畫陰影圖。
     */
    fun tileSubmitted(layoutFrame: Long, entityId: UUID, handLayoutOverride: Boolean, animating: Boolean, shadowPass: Boolean) {
        val current = pass ?: return
        if (shadowPass || layoutFrame != current.layoutFrame || entityId !in checkNotNull(binding).expected) return
        val previous = current.submissions[entityId]
        current.submissions[entityId] = Submission(
            handLayoutOverride = handLayoutOverride || previous?.handLayoutOverride == true,
            animating = animating || previous?.animating == true,
        )
    }

    /**
     * 一次世界繪製結束，判斷這一次。
     *
     * @param layoutFrame 目前的擺放幀號。
     * @param world 目前的世界。
     * @param camera 目前的鏡頭實體。
     */
    fun passFinished(layoutFrame: Long, world: Any?, camera: Any?) {
        val finished = pass ?: return
        pass = null
        val bound = checkNotNull(binding)
        if (outcome !is AutotestWaitOutcome.Pending) return
        if (world !== bound.world || camera !== bound.camera || layoutFrame != finished.layoutFrame) {
            outcome = AutotestWaitOutcome.Pending("Pass at layout frame ${finished.layoutFrame} ended with another world, camera or layout frame")
            return
        }
        val resetFrame = resets[bound.matchId to bound.openingGeneration]
        if (resetFrame == null || finished.layoutFrame <= resetFrame) {
            val opening = "${bound.matchId}/${bound.openingGeneration}"
            outcome = AutotestWaitOutcome.Pending("Layout frame ${finished.layoutFrame} is not after the reset of opening $opening (${resetFrame ?: "not applied"})")
            return
        }
        val sample = lastSample
        if (sample == null || sample.first != finished.layoutFrame) {
            outcome = AutotestWaitOutcome.Pending("Layout frame ${finished.layoutFrame} has no matching layout sample")
            return
        }
        outcome = verdict(finished, sample.second, bound.expected)
    }

    /**
     * 一次符合條件的繪製的結果，見類別說明。
     *
     * @param finished 結束的繪製。
     * @param seated 這次繪製擺放本人手牌依據的資料的來源。
     * @param expected 要觀察的牌。
     * @return 結果。
     */
    private fun verdict(finished: Pass, seated: AutotestSeatedProvenance?, expected: Set<UUID>): AutotestWaitOutcome<Long> {
        val overriddenAtStart = expected.filter { finished.tiles[it]?.handLayoutOverride == true }
        if (overriddenAtStart.isNotEmpty()) return AutotestWaitOutcome.Failed("Layout frame ${finished.layoutFrame} places $overriddenAtStart by the hand layout")
        val animatingAtStart = expected.filter { finished.tiles[it]?.animating == true }
        if (animatingAtStart.isNotEmpty()) return AutotestWaitOutcome.Pending("Layout frame ${finished.layoutFrame} starts with $animatingAtStart animating")
        val missing = expected - finished.submissions.keys
        if (missing.isEmpty()) {
            val oldProvenance = AutotestSeatedProvenance(tableId, oldMatchId, oldOpeningGeneration, oldMatchId, oldOpeningGeneration)
            val wrongPath = finished.submissions.filterValues { it.handLayoutOverride || it.animating }
            return if (seated == oldProvenance && wrongPath.isEmpty()) {
                AutotestWaitOutcome.Ready(finished.layoutFrame)
            } else {
                AutotestWaitOutcome.Failed("Layout frame ${finished.layoutFrame} drew the hand from $seated (expected $oldProvenance), not by the default path: $wrongPath")
            }
        }
        val dropped = missing.filter { finished.tiles[it]?.let { tile -> tile.present && !tile.invisible } == true }
        if (dropped.isNotEmpty()) return AutotestWaitOutcome.Failed("Layout frame ${finished.layoutFrame} did not draw $dropped although they were present and visible")
        return AutotestWaitOutcome.Pending(
            observation = "Layout frame ${finished.layoutFrame} drew ${expected.size - missing.size} of ${expected.size}; missing " +
                missing.joinToString { id -> "$id ${finished.tiles[id] ?: "unknown"}" },
        )
    }

    /**
     * 綁定的觀察對象。
     *
     * @property expected 要觀察的牌。
     * @property matchId 換上的場次。
     * @property openingGeneration 換上的開局世代。
     * @property world 世界。
     * @property camera 頂視的鏡頭實體。
     */
    private class Binding(val expected: Set<UUID>, val matchId: Uuid, val openingGeneration: Long, val world: Any, val camera: Any)

    /**
     * 進行中的一次世界繪製。
     *
     * @property layoutFrame 開始時的擺放幀號。
     * @property tiles 要觀察的牌在開始時的情況。
     * @property submissions 已畫出的要觀察的牌。
     */
    private class Pass(val layoutFrame: Long, val tiles: Map<UUID, AutotestTileAtPassStart>) {
        val submissions = mutableMapOf<UUID, Submission>()
    }

    /**
     * 一張牌在這次繪製中怎麼畫出。同一張牌畫了多次時，任一次用了布局或動畫就算。
     *
     * @property handLayoutOverride 是否以本機手牌布局畫出。
     * @property animating 是否以共享動畫畫出。
     */
    private data class Submission(val handLayoutOverride: Boolean, val animating: Boolean)
}
