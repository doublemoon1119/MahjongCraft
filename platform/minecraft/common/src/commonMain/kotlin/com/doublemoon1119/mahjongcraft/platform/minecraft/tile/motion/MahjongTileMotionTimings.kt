package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import kotlin.math.PI
import kotlin.math.sin

/**
 * 桌上牌張動畫的時間與高度：牌牆落下、開局發牌、摸牌、捨牌、整排移動與和牌演出。
 *
 * 伺服器排定動畫延遲與桌子忙碌時長，客戶端播放動畫，兩邊都從這裡取同一組數值。
 */
object MahjongTileMotionTimings {
    /**
     * 依牌牆每面墩數，算出牌牆生成掉落動畫（波浪感）從觸發到全部落地所需的總 tick 數——每面牌牆
     * `stack` 越大（越靠玩家左手邊，見 [MahjongTileTableLayout.wallPlacement] KDoc）越晚開始掉落，`stack = stacksPerSide - 1`
     * 是最後開始掉落的一墩，該墩開始掉落後還要再等一次完整的 [TileMotionAnimationSpec.DEFAULT_DURATION_TICKS]
     * 才落地。跟 [MahjongDiceTableLayout.totalAnimationTicks]（「最大 stagger + 單次動畫時長」）同一套
     * 算法模式，供呼叫端標記桌子忙碌時長使用。
     *
     * @param stacksPerSide 牌牆最長一面的墩數。
     * @return 從掉落開始到最後一墩落地的總 tick 數。
     */
    fun wallDropAnimationTicks(stacksPerSide: Int): Int = wallDropStartDelayTicks((stacksPerSide - 1).coerceAtLeast(0)) +
        TileMotionAnimationSpec.DEFAULT_DURATION_TICKS

    /**
     * 依 [TileWallPosition.stack] 算出牌牆生成掉落動畫該延遲多久才開始，供
     * `EntityMahjongTileWallPresenter` 排定每墩延遲使用。跟 [wallDropAnimationTicks] 共用同一個
     * [WAVE_STEP_TICKS]，避免呼叫端各自寫一份相同的乘法。
     *
     * @param stack 牌牆面上的零基底墩位。
     * @return 這一墩開始掉落前的延遲 tick 數。
     */
    fun wallDropStartDelayTicks(stack: Int): Int = stack * WAVE_STEP_TICKS

    /**
     * 依全域抓取次序（`0` 起算，涵蓋所有座位、所有輪次攤平成一個序列——莊家抓第一批、換下一家抓、
     * 輪完一圈才回到莊家抓下一批，見 `EntityMahjongPlayerAreaPresenter.presentInitialDeal` KDoc）算出
     * 開局發牌動畫這一次該延遲多久才開始——不像 [wallDropStartDelayTicks] 那樣所有墩其實還是各自
     * 獨立落下，這裡是刻意讓連續抓取大幅重疊：[DEAL_TURN_STAGGER_TICKS] 小於
     * [DEAL_LIFT_DURATION_TICKS]，下一次抓取甚至會在上一次的起飛動畫播到一半時就先開始，不需要等
     * 上一次的起飛播完、更不需要等牌真的落地放好，讓連續抓取的節奏更快、更連貫。供 [dealAnimationTicks]
     * 與呼叫端排定每次抓取延遲使用。
     *
     * @param turnIndex 全域抓取序列中的零基底次序。
     * @return 這次抓取動畫開始前的延遲 tick 數。
     */
    fun dealBatchStartDelayTicks(turnIndex: Int): Int = turnIndex * DEAL_TURN_STAGGER_TICKS

    /**
     * 依總抓取次數（輪數 × 座位數，見 [dealBatchStartDelayTicks] KDoc）算出翻牌動畫該延遲多久才開始
     * ——所有座位的最後一次抓取（落下階段）完整播完後，經過 [DEAL_FLIP_GAP_TICKS] 這一小段停頓，
     * 全部座位的牌才同時原地翻起（位置不變，只有姿態旋轉角內插）。跟
     * [dealAnimationTicks] 共用「最後一次抓取的延遲 + 該次本身時長」這段算法，避免兩處各自重複計算。
     *
     * @param totalTurnCount 開局發牌的總抓取次數。
     * @return 統一翻牌動畫開始前的延遲 tick 數。
     */
    fun dealFlipStartDelayTicks(totalTurnCount: Int): Int = dealBatchStartDelayTicks((totalTurnCount - 1).coerceAtLeast(0)) +
        DEAL_LIFT_DURATION_TICKS + DEAL_SNAP_GAP_TICKS + DEAL_DROP_DURATION_TICKS + DEAL_FLIP_GAP_TICKS

    /**
     * 依總抓取次數（輪數 × 座位數，見 [dealBatchStartDelayTicks] KDoc）算出開局發牌動畫（含最後統一
     * 翻牌）從觸發到全部播完所需的總 tick 數，供呼叫端標記桌子忙碌時長使用。等於 [dealFlipStartDelayTicks]
     * 加上翻牌動畫本身的時長（[DEAL_FLIP_DURATION_TICKS]）。
     *
     * @param totalTurnCount 開局發牌的總抓取次數。
     * @return 發牌及翻牌動畫完成所需的總 tick 數。
     */
    fun dealAnimationTicks(totalTurnCount: Int): Int = dealFlipStartDelayTicks(totalTurnCount) + DEAL_FLIP_DURATION_TICKS

    /**
     * 牌牆生成掉落動畫中，同一面牌牆相鄰兩墩（`stack` 差 1）開始掉落的時間差，供 [wallDropAnimationTicks]
     * 與呼叫端排定每墩延遲使用。取遊戲內比對過仍看得出波浪感的最小值。
     */
    internal const val WAVE_STEP_TICKS: Int = 1

    /**
     * 開局發牌動畫中，牌從牌山位置小幅起飛的動畫時長，供 [dealBatchStartDelayTicks]／[dealAnimationTicks]
     * 使用。公開（非 `internal`）讓版本層的動畫實作能直接引用同一個值當作 [AnimationStep.PlayMotion] 的
     * `durationTicks`，不需要另外複製一份可能忘記同步的數字。
     */
    const val DEAL_LIFT_DURATION_TICKS: Int = 4

    /** 開局發牌動畫中，牌從起飛頂點瞬間重新排列到手牌列上空後，落下到最終手牌位置的動畫時長。公開理由同 [DEAL_LIFT_DURATION_TICKS]。 */
    const val DEAL_DROP_DURATION_TICKS: Int = 5

    /**
     * 開局發牌動畫中，起飛完成、瞬間重新排列到手牌列上空那一刻起，到真正解除隱形開始落下之間的短暫
     * 間隔——這段期間牌是隱形的（見 `TileAnimationSteps.scheduleDealBatch`），
     * 讓「重新排成一列」感覺像是刻意的一個轉場動作，不是無縫瞬移。公開理由同 [DEAL_LIFT_DURATION_TICKS]。
     */
    const val DEAL_SNAP_GAP_TICKS: Int = 2

    /**
     * 開局發牌動畫中，連續兩次抓取「開始」之間的間隔——刻意小於 [DEAL_LIFT_DURATION_TICKS]，讓下一次
     * 抓取在上一次起飛動畫「播到一半」就先開始，不必等上一次的起飛都播完，兩次抓取的起飛動作會有一小
     * 段同時進行，讓連續抓取的節奏更快、更連貫。重新排列＋落下就更不用等了，理由見
     * [dealBatchStartDelayTicks]。`internal` 理由同 [MahjongTileTableLayout.CORNER_GAP_RATIO]。
     */
    internal const val DEAL_TURN_STAGGER_TICKS: Int = 3

    /**
     * 開局發牌動畫中，所有座位的最後一次抓取都落地後，到全部座位的牌同時開始原地翻起之間的短暫停頓，
     * 供 [dealFlipStartDelayTicks] 使用——讓「全部落地」跟「一起翻起」感覺是兩個分開的動作，不是無縫
     * 接續。遊戲內驗證後從 3 調高，原本的量級太短，最後一手剛摸進來就緊接著翻牌，感覺不夠自然。公開
     * 理由同 [DEAL_LIFT_DURATION_TICKS]。
     */
    const val DEAL_FLIP_GAP_TICKS: Int = 15

    /**
     * 開局發牌動畫中，翻牌動畫（姿態從蓋牌轉直立，位置不變）的動畫時長，供
     * [dealFlipStartDelayTicks]／[dealAnimationTicks] 使用。公開理由同
     * [DEAL_LIFT_DURATION_TICKS]。
     */
    const val DEAL_FLIP_DURATION_TICKS: Int = 4

    /**
     * 摸牌動畫起飛階段的相對高度，跟開局發牌動畫共用同一套「起飛→隱形傳送→落下」節奏（見
     * `TileAnimationSteps.schedulePlannedMotion` 的 [TileMotionKind.DRAW]），差別只在摸牌落下時直接是目的地的姿態、
     * 不需要額外的翻牌步驟——摸牌是單張、高頻的動作，直接面向玩家出現比蓋牌後再翻更符合直覺。
     *
     * 這是標準大小的牌使用的高度，其他大小以 [scaledHeight] 換算。
     */
    const val DRAW_LIFT_HEIGHT: Double = 0.4

    /** 摸牌動畫起飛階段的動畫時長，供這個物件以外的呼叫端引用，理由同 [DEAL_LIFT_DURATION_TICKS]。 */
    const val DRAW_LIFT_DURATION_TICKS: Int = 4

    /** 摸牌動畫起飛完成、隱形傳送到摸牌位上空後，到解除隱形開始落下之間的短暫間隔，理由同 [DEAL_SNAP_GAP_TICKS]。 */
    const val DRAW_SNAP_GAP_TICKS: Int = 2

    /** 摸牌動畫落下階段的動畫時長，理由同 [DEAL_DROP_DURATION_TICKS]。 */
    const val DRAW_DROP_DURATION_TICKS: Int = 5

    /**
     * 捨牌動畫是一次連續可見的拋物線飛行（不隱形、不傳送），從手牌位置直接飛到牌河位置，途中姿態從
     * 面向玩家的直立牌連續轉成攤平面朝上——跟摸牌／發牌刻意不同：丟牌是玩家自己主動觸發、全場最高頻
     * 的即時操作，玩家丟牌當下早就知道牌面內容，不需要摸牌／發牌那種「隱形揭曉」的儀式感，反而應該
     * 像現實丟牌一樣是一個連續、看得見、俐落的動作。
     * 側身旋轉（立直宣告牌）不連續內插，直接在動畫一開始就用最終 yaw 起飛。
     *
     * 這個值是拋物線頂點的額外高度。
     */
    const val DISCARD_ARC_HEIGHT: Double = 0.3

    /** 捨牌動畫的動畫總時長，理由同 [DISCARD_ARC_HEIGHT]。 */
    const val DISCARD_FLIGHT_DURATION_TICKS: Int = 5

    /** 牌移入副露或移出區時，從抬起到同一家其他牌開始讓位的時間。讓位在牌飛行途中進行，牌在位置讓開時落地。 */
    const val CLAIM_LIFT_TICKS: Int = 2

    /** 同一排內越過其他牌時往前進方向傾斜的角度。 */
    const val ROW_ARC_LEAN_DEGREES: Float = 15.0f

    /**
     * 同一排內越過其他牌時的提起高度：牌往前進方向傾斜後，後方較低的那個角剛好貼著直立牌的上緣滑過。牌繞底部中心傾斜，
     * 後角比底部中心低半個牌寬乘上傾斜角的正弦。
     *
     * @param size 桌上的牌大小。
     * @return 提起高度。
     */
    fun rowArcHeight(size: MahjongTileSize): Double = size.height + size.width / 2.0 * sin(ROW_ARC_LEAN_DEGREES * PI / 180.0)

    /**
     * 依桌上的牌大小換算抬起或落下的高度，讓動作與牌維持相同比例。
     *
     * @param height 標準大小（[MahjongTileSize.BASE]）的牌使用的高度，例如 [DRAW_LIFT_HEIGHT]。
     * @param size 桌上的牌大小。
     * @return 這個大小的牌使用的高度。
     */
    fun scaledHeight(height: Double, size: MahjongTileSize): Double = height * size.height / MahjongTileSize.BASE.height

    /** 同一排內越過其他牌的時長：提起、沿上緣滑行、落下插入。 */
    const val ROW_ARC_DURATION_TICKS: Int = 12

    /**
     * 同一排有多張牌一起越過其他牌時，每高一層晚起飛的時間，見 [TableStepMotionPlanner.crossingLayers]。
     *
     * 這時整排依序播放，彼此不會碰撞：
     * 1. 越過其他牌的牌從下層開始依序原地升起，在空中等候。
     * 2. 全部升起後一起橫移到新格位上方，讓位的牌同時平移。
     * 3. 橫移與讓位都完成後一起落下。
     */
    const val ROW_ARC_STAGGER_TICKS: Int = 3

    /** 同一排有多張牌一起越過其他牌時，每張牌原地升起的時長。 */
    const val ROW_CROSSING_LIFT_TICKS: Int = 3

    /** 同一排有多張牌一起越過其他牌時，橫移與讓位的時長。 */
    const val ROW_CROSSING_CARRY_TICKS: Int = 8

    /** 同一排有多張牌一起越過其他牌時，最後一起落下的時長。 */
    const val ROW_CROSSING_LOWER_TICKS: Int = 3

    /**
     * 同一排第 [layer] 層越過其他牌時的提起高度：每高一層多一個牌高，從下一層的牌上方越過。
     *
     * @param size 桌上的牌大小。
     * @param layer 層數，從 0 開始。
     * @return 提起高度。
     */
    fun rowArcHeight(size: MahjongTileSize, layer: Int): Double = rowArcHeight(size) + layer * size.height

    /**
     * 第 [layer] 層的牌相對這一排動作開始時起飛的時間。
     *
     * @param layer 層數，從 0 開始。
     * @return 起飛的 tick。
     */
    fun rowCrossingTakeOffTick(layer: Int): Int = layer * ROW_ARC_STAGGER_TICKS

    /**
     * 最上層是 [topLayer] 時，全部升起、開始橫移與讓位的時間，相對這一排動作開始。
     *
     * @param topLayer 這一排最上層的層數，大於 0。
     * @return 開始橫移的 tick。
     */
    fun rowCrossingCarryStartTick(topLayer: Int): Int = rowCrossingTakeOffTick(topLayer) + ROW_CROSSING_LIFT_TICKS

    /**
     * 最上層是 [topLayer] 時，橫移與讓位完成、開始落下的時間，相對這一排動作開始。
     *
     * @param topLayer 這一排最上層的層數，大於 0。
     * @return 開始落下的 tick。
     */
    fun rowCrossingLowerStartTick(topLayer: Int): Int = rowCrossingCarryStartTick(topLayer) + ROW_CROSSING_CARRY_TICKS

    /**
     * 最上層是 [topLayer] 時，越過其他牌的牌全部落下的時間，相對這一排動作開始。
     *
     * @param topLayer 這一排最上層的層數，大於 0。
     * @return 落下完成的 tick。
     */
    fun rowCrossingEndTick(topLayer: Int): Int = rowCrossingLowerStartTick(topLayer) + ROW_CROSSING_LOWER_TICKS

    /** 牌在手牌與自己的走道之間飛行的時長。 */
    const val LANE_FLIGHT_DURATION_TICKS: Int = 16

    /**
     * 牌在手牌與自己的走道之間飛行時抬起的高度，讓直立的牌也能從兩層的牌牆上方越過。
     *
     * @param size 桌上的牌大小。
     * @return 抬起的高度。
     */
    fun laneFlightArcHeight(size: MahjongTileSize): Double = size.depth * WALL_LAYERS + size.height

    /** 交給其他玩家的牌沿走道滑行時，每移動一個世界方塊所需的 tick 數。 */
    const val PASS_TICKS_PER_BLOCK: Double = 16.0

    /** 交給其他玩家的牌繞過桌角的圓角半徑。走道離桌心近，用比牌牆大的圓角讓整圈路線接近圓形。 */
    const val PASS_CORNER_RADIUS: Double = 0.45

    /** 牌牆疊起的層數。 */
    private const val WALL_LAYERS = 2

    /**
     * 胡牌展示中，手牌瞬間整理到位後、開始倒牌流程前的短暫等待。
     */
    const val WIN_POST_REORDER_DELAY_TICKS: Int = 5

    /**
     * 自摸那張單獨倒下前的等待，約 0.8 秒。本人的手牌移到鏡頭前面時，在這段時間內回到桌上立好，之後才開始倒牌。
     */
    const val WIN_WINNING_TILE_LAYDOWN_DELAY_TICKS: Int = 16

    /**
     * 胡牌慶祝演出中，牌姿態從立牌轉平放（牌面朝上）「倒下」的動畫時長，供自摸牌單獨倒下與其餘手牌
     * 一起倒下這兩個步驟共用。位置不變，只有姿態旋轉角內插，手法比照 [DEAL_FLIP_DURATION_TICKS]。
     */
    const val WIN_LAYDOWN_DURATION_TICKS: Int = 4

    /**
     * 自摸牌單獨倒下後，到其餘手牌一起倒下前的等待，約 0.8 秒。
     * 榮和或搶槓時，從整理到位後的短暫停頓結束時起算。
     */
    const val WIN_PRE_HAND_LAYDOWN_DELAY_TICKS: Int = 16

    /** 胡牌慶祝演出中，手牌一起倒下播完到引雷三叉戟開始落下之間的等待，約 0.8 秒。 */
    const val WIN_PRE_EFFECT_DELAY_TICKS: Int = 16

    /** 引雷三叉戟從牌面上方落到胡牌張的時長。 */
    const val WIN_TRIDENT_FALL_DURATION_TICKS: Int = 6

    /** 三叉戟插中胡牌張後顫動並等待閃電落下的時長。 */
    const val WIN_TRIDENT_SETTLE_DURATION_TICKS: Int = 8

    /** 胡牌閃電相對整段降臨特效開始的 tick。 */
    const val WIN_LIGHTNING_START_TICK: Int = WIN_TRIDENT_FALL_DURATION_TICKS + WIN_TRIDENT_SETTLE_DURATION_TICKS

    /** 三叉戟引雷前搖與後續閃電、環形電弧的完整播放時長。 */
    const val WIN_EFFECT_DURATION_TICKS: Int = WIN_LIGHTNING_START_TICK + 30
}
