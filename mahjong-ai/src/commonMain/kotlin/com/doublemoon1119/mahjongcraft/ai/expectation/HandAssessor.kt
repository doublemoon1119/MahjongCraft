package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.ExpectationParameters
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.InformationLevel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.module.PositionRules
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
import com.doublemoon1119.mahjongcraft.logic.tile.TileInterpretationPolicy
import kotlin.uuid.Uuid
/**
 * 一手等待摸牌的手牌的評估結果。
 *
 * @property shanten 向聽數。聽牌為 0。
 * @property outlook 本局剩餘時間內的和牌前景。
 * @property tenpaiProfile 聽牌時的和牌率與點數。未聽牌時為 null。
 * @property estimatedValuePerWin 兩向聽以上時假設的每次和牌點數。以實際手牌計算打點時為 null。
 */
internal data class HandAssessment(
    val shanten: Int,
    val outlook: WinOutlook,
    val tenpaiProfile: TenpaiProfile?,
    val estimatedValuePerWin: Double? = null,
) {
    /**
     * 把兩向聽以上假設的每次和牌點數降到不超過 [valuePerWin]。以實際手牌計算打點的評估不變。
     *
     * @param valuePerWin 允許的每次和牌點數上限。
     * @return 套用上限後的評估。估值不超過上限或非估算打點時回傳原評估。
     */
    fun cappedAt(valuePerWin: Double): HandAssessment {
        val estimated = estimatedValuePerWin ?: return this
        if (estimated <= valuePerWin) return this
        return copy(
            outlook = outlook.copy(expectedValue = outlook.winProbability * valuePerWin),
            estimatedValuePerWin = valuePerWin,
        )
    }
}

/**
 * 以評估者本人為觀察者的假設視角：評估者的手牌與牌河換成假設動作完成後的樣子。
 *
 * @property id 在同一次決策內區分不同假設的編號，用於快取。
 * @property view 假設後的局面視角。
 */
internal class HypotheticalView(
    val id: Int,
    val view: PositionView,
)

/**
 * 評估等待摸牌的手牌在本局的和牌前景。
 *
 * - 聽牌時逐張詢問規則自摸與榮和的點數。
 * - 一向聽時列舉每種讓手牌聽牌的進張與最佳捨牌。
 *   列舉聽牌後的點數時使用列舉起點的假設視角，不把之後打出的牌加入牌河，
 *   因此不計入那張牌讓自己不能榮和的影響（例如日麻的振聽）。
 * - 兩向聽以上以有效牌張數遞推。
 * - 同一次決策內快取向聽數與點數計算結果。
 *
 * @property level 可使用的資訊範圍。
 * @property parameters 估計參數。
 * @property selfId 評估者本人。
 * @property rules 本局規則的規則查詢。
 * @property opponentModel 本局規則的對手模型，提供無法具體估算時的基準打點。
 * @property shantenCalculator 規則的向聽計算。
 * @property interpretation 規則的牌面正規化。
 * @property tileOrder 規則牌序，用於穩定排序。
 * @property unseen 評估者眼中的未見牌。
 * @property outlook 本局剩餘的和牌機會。
 * @property placement 點數與名次的換算。
 * @property flatWinPoints 目前手牌的基準打點。[InformationLevel.winValueDetail] 小於 1 時與規則算出的點數依比例混合。
 */
internal class HandAssessor(
    private val level: InformationLevel,
    private val parameters: ExpectationParameters,
    private val selfId: Uuid,
    private val rules: PositionRules,
    private val opponentModel: OpponentModel,
    private val shantenCalculator: ShantenCalculator,
    private val interpretation: TileInterpretationPolicy,
    private val tileOrder: TileOrder,
    private val unseen: UnseenTileCounts,
    private val outlook: DrawOutlook,
    private val placement: PlacementUtility,
    private val flatWinPoints: Double,
) {
    /**
     * 手牌內容相同即視為相同的快取鍵。
     *
     * @property tiles 依規則牌序排列的立牌牌值，保留組件特性。
     * @property meldTypes 副露種類，依副露順序排列。
     * @property meldTiles 各副露中的完整牌值，分組並依規則牌序排列。
     */
    private data class HandKey(
        val tiles: List<TileValue>,
        val meldTypes: List<MeldType>,
        val meldTiles: List<List<TileValue>>,
    )

    /**
     * 一次和牌點數詢問的快取鍵。
     *
     * @property viewId 假設視角的編號。
     * @property hand 不含和牌張的手牌。
     * @property tile 和牌張的完整牌值。
     * @property isTsumo 是否自摸。
     * @property declarations 假設已宣告的動作。
     */
    private data class WinValueKey(
        val viewId: Int,
        val hand: HandKey,
        val tile: TileValue,
        val isTsumo: Boolean,
        val declarations: Set<GameAction.Extension>,
    )

    /** 已計算的向聽結果。 */
    private val shantenByHand = HashMap<HandKey, ShantenResult>()

    /** 已詢問的和牌點數。 */
    private val winValueByKey = HashMap<WinValueKey, WinValue>()

    /**
     * 評估 [hand] 的和牌前景。
     *
     * @param hand 要評估的手牌。
     * @param view 評估時使用的假設視角。
     * @param declarations 假設和牌前已經宣告的動作。
     * @return 該手牌的向聽數與和牌前景評估。
     */
    fun assess(
        hand: Hand,
        view: HypotheticalView,
        declarations: Set<GameAction.Extension>,
    ): HandAssessment = when (val result = shanten(hand)) {
        ShantenResult.Complete -> HandAssessment(shanten = 0, outlook = WinOutlook.NONE, tenpaiProfile = null)

        is ShantenResult.Tenpai -> {
            val profile = tenpaiProfile(hand, view, result.winningTiles, declarations, unseen)
            HandAssessment(shanten = 0, outlook = profile.outlook(outlook.ownDraws, outlook), tenpaiProfile = profile)
        }

        is ShantenResult.NotTenpai -> if (result.shanten == 1) {
            // 只剩一次以下的摸牌時，摸到聽牌後已沒有和牌機會，不必列舉進張。
            HandAssessment(
                shanten = 1,
                outlook = if (outlook.ownDraws <= 1) WinOutlook.NONE else oneShantenOutlook(tenpaiBranches(hand, view, declarations), outlook),
                tenpaiProfile = null,
            )
        } else {
            distantHandAssessment(hand, view, result.shanten)
        }
    }

    /**
     * [hand] 的向聽數。已和牌為 -1、聽牌為 0。
     *
     * @param hand 要查詢的手牌。
     * @return 向聽數。已和牌為 -1。
     */
    fun shantenOf(hand: Hand): Int = when (val result = shanten(hand)) {
        ShantenResult.Complete -> -1
        is ShantenResult.Tenpai -> 0
        is ShantenResult.NotTenpai -> result.shanten
    }

    /**
     * 依規則正規化的牌面。
     *
     * @param tile 要正規化的牌面。
     * @return 規則比較時使用的標準牌面。
     */
    fun canonical(tile: Tile): Tile = interpretation.canonicalize(tile)

    /**
     * 聽牌手牌的和牌率與點數。
     *
     * 規則回傳的可和牌面先依規則正規化並去除重複，再依未見牌的完整牌值分別計算點數。
     * 同一種聽牌有不同的實際牌面時（例如日麻的赤五與普通五），依各自的未見張數分別計算點數。
     *
     * @param hand 聽牌時的手牌。
     * @param view 本次評估使用的假設局面。
     * @param waits 規則計算出的可和牌面。
     * @param declarations 假設和牌前已宣告的動作。
     * @param counts 用來按實際牌面分配張數的未見牌計數。
     * @return 聽牌時的和牌率與點數 profile。
     */
    private fun tenpaiProfile(
        hand: Hand,
        view: HypotheticalView,
        waits: List<Tile>,
        declarations: Set<GameAction.Extension>,
        counts: UnseenTileCounts,
    ): TenpaiProfile {
        val waitValues = waits.mapTo(LinkedHashSet()) { canonical(it) }.flatMap { kind ->
            counts.faces(kind).map { (face, count) ->
                WaitValue(
                    count = count,
                    tsumoValue = winValue(hand, view, face, isTsumo = true, declarations = declarations),
                    ronValue = winValue(hand, view, face, isTsumo = false, declarations = declarations),
                )
            }
        }
        return TenpaiProfile.of(waitValues, counts.total)
    }

    /**
     * 一向聽手牌每一種讓它聽牌的進張，以及進張後打出最佳一張牌的聽牌結果。
     *
     * 同一種牌的不同實際牌面（例如日麻的赤五與普通五）視為不同的進張，各自依未見張數計算。聽牌時可選擇不宣告，或宣告規則回報的 [PositionRules.prospectiveDeclarations] 之一並付出宣告成本。
     *
     * @param hand 一向聽時的手牌。
     * @param view 起始的假設局面。
     * @param declarations 起始狀態已宣告的動作。
     * @return 各種有效進張及其最佳捨牌後的聽牌選項。
     */
    private fun tenpaiBranches(
        hand: Hand,
        view: HypotheticalView,
        declarations: Set<GameAction.Extension>,
    ): List<TenpaiBranch> {
        if (unseen.total == 0) return emptyList()
        val choices = listOf(declarations) + rules.prospectiveDeclarations(view.view, hand)
            .filterNot { it in declarations }
            .map { declarations + it }
        return unseen.kinds.flatMap { kind -> unseen.faces(kind) }.mapNotNull { (face, count) ->
            val afterDraw = unseen.without(face)
            val drawn = hand.addTile(IdentifiedTile(id = Uuid.NIL, tile = face.tile, components = face.components))
            distinctDiscardIndices(drawn)
                .mapNotNull { index ->
                    val rest = drawn.withoutTileAt(index)
                    val waits = (shanten(rest) as? ShantenResult.Tenpai)?.winningTiles ?: return@mapNotNull null
                    TenpaiBranch(
                        drawProbability = count.toDouble() / unseen.total,
                        options = choices.map { choice ->
                            TenpaiOption(
                                profile = tenpaiProfile(rest, view, waits, choice, afterDraw),
                                cost = declarationCost(view, choice - declarations),
                            )
                        },
                    )
                }
                .maxByOrNull { it.outlook(outlook.ownDraws - 1, outlook).expectedValue }
        }
    }

    /**
     * 宣告 [declarations] 立即付出的點數。和牌時會以打點的一部分收回，因此不換算名次。
     *
     * @param view 宣告生效前的假設局面。
     * @param declarations 此次新增的規則擴充宣告。
     * @return 宣告效果的點數成本總和。
     */
    private fun declarationCost(view: HypotheticalView, declarations: Set<GameAction.Extension>): Double = declarations.sumOf { declaration ->
        rules.declarationEffect(view.view, declaration).cost.toDouble()
    }

    /**
     * 兩向聽以上：第一步使用實際的有效牌張數，之後每一步使用一般有效牌張數（實際較少時取實際值），
     * 聽牌後使用一般聽牌張數，打點使用規則的基準打點。
     *
     * @param hand 目前兩向聽以上的手牌。
     * @param view 此手牌對應的假設局面。
     * @param shanten 目前向聽數。
     * @return 使用遠向聽近似值建立的評估。
     */
    private fun distantHandAssessment(hand: Hand, view: HypotheticalView, shanten: Int): HandAssessment {
        val value = detailedValue(opponentModel.baselineWinValue(view.view, selfId).toDouble())
        // 向聽數不少於剩餘摸牌次數時已無法和牌，不必試算進張。基準打點仍要取得，同一次決策的打點上限會用到。
        if (unseen.total == 0 || shanten >= outlook.ownDraws) {
            return HandAssessment(shanten = shanten, outlook = WinOutlook.NONE, tenpaiProfile = null, estimatedValuePerWin = value)
        }
        val advancingCount = unseen.kinds
            .filter { kind -> unseen[kind] > 0 && advances(hand, kind, shanten) }
            .sumOf { unseen[it] }
        val firstAdvanceRate = advancingCount.toDouble() / unseen.total
        // 假設的聽牌張數不會多於還沒看到的牌，否則和牌機率會超過 1。
        val typicalRate = minOf(parameters.typicalWaitTiles, unseen.total).toDouble() / unseen.total
        return HandAssessment(
            shanten = shanten,
            outlook = distantOutlook(
                shanten = shanten,
                firstAdvanceRate = firstAdvanceRate,
                laterAdvanceRate = minOf(firstAdvanceRate, parameters.typicalAdvanceTiles.toDouble() / unseen.total),
                tenpaiProfile = TenpaiProfile(tsumoRate = typicalRate, ronRate = typicalRate, tsumoValue = value, ronValue = value),
                outlook = outlook,
            ),
            tenpaiProfile = null,
            estimatedValuePerWin = value,
        )
    }

    /**
     * 摸進 [kind] 並打出最佳一張牌後，向聽數是否低於 [shanten]。
     *
     * @param hand 摸牌前的手牌。
     * @param kind 假設摸進的正規化牌面。
     * @param shanten 目前的向聽數。
     * @return 是否至少前進一向聽。
     */
    private fun advances(hand: Hand, kind: Tile, shanten: Int): Boolean {
        val drawn = hand.addTile(IdentifiedTile(Uuid.NIL, kind))
        return distinctDiscardIndices(drawn).any { shantenOf(drawn.withoutTileAt(it)) < shanten }
    }

    /**
     * 評估者以 [tile] 和牌的點數。依規則不能以此方式和牌時為 null。
     *
     * @param hand 和牌前的手牌。
     * @param view 和牌時使用的假設局面。
     * @param tile 自摸或榮和的完整牌值。
     * @param isTsumo 是否以自摸方式和牌。
     * @param declarations 假設和牌前已宣告的動作。
     * @return 依資訊等級調整後的點數價值。規則判定不能和牌時為 null。
     */
    private fun winValue(
        hand: Hand,
        view: HypotheticalView,
        tile: TileValue,
        isTsumo: Boolean,
        declarations: Set<GameAction.Extension>,
    ): Double? {
        val key = WinValueKey(view.id, keyOf(hand), tile, isTsumo, declarations)
        val result = winValueByKey.getOrPut(key) {
            rules.winValue(
                view = view.view,
                hand = hand,
                winningTile = tile,
                isTsumo = isTsumo,
                declarations = declarations,
            )
        }
        return when (result) {
            is WinValue.Points -> detailedValue(result.points.toDouble())
            WinValue.Unknown -> detailedValue(opponentModel.baselineWinValue(view.view, selfId).toDouble())
            WinValue.NotWinnable -> null
        }
    }

    /**
     * 依 [InformationLevel.winValueDetail] 混合 [points] 與目前手牌的基準打點，再換算為名次考量後的價值。
     *
     * @param points 規則或對手模型提供的和牌點數估值。
     * @return 依資訊等級與名次設定調整後的價值。
     */
    private fun detailedValue(points: Double): Double {
        val detail = level.winValueDetail
        return placement.gain((1 - detail) * flatWinPoints + detail * points)
    }

    /**
     * 已快取的向聽計算。
     *
     * @param hand 要計算向聽數的手牌。
     * @return 規則向聽計算器的結果。
     */
    private fun shanten(hand: Hand): ShantenResult = shantenByHand.getOrPut(keyOf(hand)) { shantenCalculator.calculate(hand) }

    /**
     * [hand] 的快取鍵。
     *
     * @param hand 要轉成快取鍵的手牌。
     * @return 不包含識別碼、保留組件特性的手牌鍵。
     */
    private fun keyOf(hand: Hand): HandKey = HandKey(
        tiles = hand.standingTiles.map { it.toValue() }.sortedWith(tileOrder.valueOrder),
        meldTypes = hand.melds.map { it.type },
        meldTiles = hand.melds.map { meld -> meld.tiles.map { it.toValue() }.sortedWith(tileOrder.valueOrder) },
    )
}

/**
 * 每種完整牌值各取第一張的位置，保留牌面相同但特性不同的捨牌選擇。
 *
 * @param hand 要列舉候選位置的手牌。
 * @return 每種牌值各自第一張牌的索引。
 */
internal fun distinctDiscardIndices(hand: Hand): List<Int> = hand.tiles.withIndex().distinctBy { it.value.toValue() }.map { it.index }

/**
 * 拿掉第 [index] 張立牌後的手牌。
 *
 * @param index 要移除的立牌索引。
 * @return 不含該張牌的新手牌。
 */
internal fun Hand.withoutTileAt(index: Int): Hand = copy(tiles = tiles.filterIndexed { i, _ -> i != index })
