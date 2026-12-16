package com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import kotlin.uuid.Uuid

/** 自摸時每一本場由其他每位玩家各付的點數。榮和時放銃者一人付「這個點數 × 其他玩家人數」。 */
const val RIICHI_COMBO_BONUS_TSUMO_POINTS_PER_PAYER: Int = 100

/**
 * 榮和時每一本場的點數：[RIICHI_COMBO_BONUS_TSUMO_POINTS_PER_PAYER] × 規則人數中的其他玩家數（四人 300、三人 200）。
 *
 * @param playerCount 規則的對局人數。
 */
internal fun riichiComboBonusRonPoints(playerCount: Int): Int = RIICHI_COMBO_BONUS_TSUMO_POINTS_PER_PAYER * (playerCount - 1)

/**
 * 本場數乘上每一本場的點數。
 *
 * @param comboCount 本場數。
 * @param pointsPerCombo 每一本場的點數。
 * @return 本場點數。
 * @throws IllegalStateException 乘積超出 [Int] 範圍時。
 */
internal fun riichiComboPoints(comboCount: Int, pointsPerCombo: Int): Int = riichiPointsInIntRange(comboCount.toLong() * pointsPerCombo) {
    "Combo bonus of $comboCount combos"
}

/**
 * 確認點數在 [Int] 範圍內。
 *
 * @param points 以 [Long] 算出的點數。
 * @param subject 點數的描述，用於錯誤訊息。
 * @return 轉成 [Int] 的點數。
 * @throws IllegalStateException 超出 [Int] 範圍時。
 */
internal inline fun riichiPointsInIntRange(points: Long, subject: () -> String): Int {
    check(points in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "${subject()} overflows: $points" }
    return points.toInt()
}

/**
 * 日麻本場的付款分攤。
 *
 * 每本場總額見 [riichiComboBonusRonPoints]。
 *
 * - 一般榮和：放銃者支付 本場數 × 每本場總額。
 * - 一般自摸（含流局滿貫）：其他仍在局中的每位玩家各付 本場數 × [RIICHI_COMBO_BONUS_TSUMO_POINTS_PER_PAYER]。
 * - 包牌自摸，或包牌責任者本人放銃：責任者一人支付 本場數 × 每本場總額。
 * - 第三方放銃給被包者：放銃者與責任者各付 本場數 × 每本場總額的一半。
 *
 * @param tableState 目前的桌況（尚未套用本次胡牌結算）。
 * @param winnerId 收取本場的贏家 Uuid。
 * @param discarderId 放銃者 Uuid。自摸或流局滿貫為 null。
 * @param paoPlayerId 本次胡牌成立包牌時的責任者 Uuid。沒有包牌時為 null。
 * @return 每位付款者應支付的本場點數。本場數為 0 時回傳空 map。
 * @throws IllegalStateException 本場點數超出 [Int] 範圍時。
 */
internal fun riichiComboBonusPayments(
    tableState: TableState,
    winnerId: Uuid,
    discarderId: Uuid?,
    paoPlayerId: Uuid?,
): Map<Uuid, Int> {
    val comboCount = tableState.comboCount
    if (comboCount <= 0) return emptyMap()
    val fullBonus = riichiComboPoints(comboCount = comboCount, pointsPerCombo = riichiComboBonusRonPoints(tableState.config.maxPlayers))
    return when {
        paoPlayerId != null && (discarderId == null || discarderId == paoPlayerId) -> mapOf(paoPlayerId to fullBonus)
        paoPlayerId != null && discarderId != null -> mapOf(discarderId to fullBonus / 2, paoPlayerId to fullBonus / 2)
        discarderId != null -> mapOf(discarderId to fullBonus)
        else ->
            tableState.activePlayers
                .filter { it.id != winnerId }
                .associate { it.id to riichiComboPoints(comboCount = comboCount, pointsPerCombo = RIICHI_COMBO_BONUS_TSUMO_POINTS_PER_PAYER) }
    }
}

/**
 * 贏家本次胡牌的包牌責任者：依 [RiichiPaoLiability.direction] 找出相對於 [winnerId] 位於該方向的玩家。
 *
 * @param winnerId 被包的贏家 Uuid。
 * @param paoLiability 贏家身上成立的包牌責任。
 * @return 包牌責任者 Uuid。
 */
internal fun TableState.riichiPaoPlayerId(winnerId: Uuid, paoLiability: RiichiPaoLiability): Uuid = players
    .first { relativeDirectionOf(winnerId, it.id) == paoLiability.direction }
    .id
