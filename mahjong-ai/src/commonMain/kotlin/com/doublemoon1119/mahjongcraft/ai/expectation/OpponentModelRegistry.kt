package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ThreatEstimate
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import kotlin.uuid.Uuid
/**
 * 依規則模組 ID 管理對手模型的可凍結登記表。擴充只透過 [OpponentModelRegistrar] 登記。
 *
 * - 沒有登記的規則使用 [NeutralOpponentModel]。
 * - 內建與第三方規則以同一個 [register] 登記，不具特權。
 * - 登記的模型回傳的危險度不是 0 到 1 的數字，或基準打點為負數時，拋出 [IllegalStateException]，使用該估計的決策失敗。
 * - 以進階深度建立時，登記的模型外面一律再套用所有規則共用的讀牌（[ReadingOpponentModel]）。
 *   規則自己的模型只需要負責規則專屬的估計。
 */
class OpponentModelRegistry : OpponentModelRegistrar {
    /** 依規則模組 ID 索引的對手模型建立方式。 */
    private val factoriesByRuleModuleId = linkedMapOf<String, (MahjongRuleModule<*>, ReadingDepth) -> OpponentModel>()

    /** 是否已禁止後續登記。 */
    private var frozen = false

    /** 目前已登記的規則模組 ID，依登記順序排列。 */
    override val registrationKeys: Set<String> get() = factoriesByRuleModuleId.keys.toSet()

    /**
     * 登記 definition 指定的對手模型。每次建立模型時，以該局的規則模組與決策者的讀牌深度呼叫其 factory 一次。
     *
     * 凍結後或重複登記同一個 definition 的規則時拋出例外。
     *
     * @param definition 規則模組識別碼與對手模型延遲工廠。
     */
    override fun register(definition: OpponentModelDefinition) {
        check(!frozen) { "Opponent model registry is frozen" }
        NamespacedId.requireValid(definition.ruleModuleId) { "Rule module ID must be namespaced: ${definition.ruleModuleId}" }
        require(definition.ruleModuleId !in factoriesByRuleModuleId) { "Opponent model already registered for ${definition.ruleModuleId}" }
        factoriesByRuleModuleId[definition.ruleModuleId] = definition.factory
    }

    /**
     * 禁止後續登記。
     *
     * 凍結後呼叫 [register] 會拋出例外。既有登記仍可用於 [create]。
     */
    fun freeze() {
        frozen = true
    }

    /**
     * 建立 [module] 以 [depth] 讀牌的對手模型。沒有登記時為 [NeutralOpponentModel]。
     *
     * - 進階深度時外面再套用共用的讀牌。
     * - 沒有登記的規則，讀牌倍率限制在 [NEUTRAL_READING_FACTOR_RANGE]。不知道規則時無法確認推測的準確度，因此只做溫和的調整。
     * - 規則確定不能榮和的牌不受這個限制。
     *
     * @param module 本局使用的規則模組。
     * @param depth 決策者要求的讀牌深度。
     * @return 該規則與深度對應的對手模型。
     */
    fun create(module: MahjongRuleModule<*>, depth: ReadingDepth): OpponentModel {
        val registered = factoriesByRuleModuleId[module.id]?.invoke(module, depth)?.let(::ContractCheckedOpponentModel)
        val model = registered ?: NeutralOpponentModel(depth)
        if (depth == ReadingDepth.BASIC) return model
        val interpretation = module.createTileInterpretationPolicy()
        val rules = module.createPositionRules()
        return ReadingOpponentModel(
            delegate = model,
            rules = rules,
            interpretation = interpretation,
            reading = OpponentReading(interpretation = interpretation, rules = rules),
            factorRange = if (registered == null) NEUTRAL_READING_FACTOR_RANGE else UNLIMITED_READING_FACTOR_RANGE,
        )
    }

    /** [OpponentModelRegistry] 的常數。 */
    internal companion object {
        /** 沒有登記專屬模型的規則，讀牌倍率允許的範圍。 */
        val NEUTRAL_READING_FACTOR_RANGE: ClosedFloatingPointRange<Double> = 0.5..1.5

        /** 有登記專屬模型的規則，讀牌倍率不另外限制。 */
        val UNLIMITED_READING_FACTOR_RANGE: ClosedFloatingPointRange<Double> = 0.0..Double.MAX_VALUE
    }
}

/**
 * 檢查 [delegate] 的估計符合 [OpponentModel] 的約定，其他估計直接使用 [delegate]：
 * - [OpponentModel.baselineWinValue] 不為負數。
 * - [OpponentModel.discardDanger] 介於 0 到 1。
 *
 * 聽牌可能性與預估打點由 [ThreatEstimate] 建立時自行檢查。
 *
 * @property delegate 登記的對手模型。
 */
internal class ContractCheckedOpponentModel(internal val delegate: OpponentModel) : OpponentModel by delegate {
    /**
     * [delegate] 估計的基準打點。
     *
     * @throws IllegalStateException [delegate] 回傳負數時。
     */
    override fun baselineWinValue(view: PositionView, playerId: Uuid): Int {
        val points = delegate.baselineWinValue(view, playerId)
        check(points >= 0) { "Opponent model returned baseline win value $points for $playerId, below 0" }
        return points
    }

    /**
     * [delegate] 估計的危險度。
     *
     * @throws IllegalStateException [delegate] 回傳的值不在 0 到 1 之間，或不是數字時。
     */
    override fun discardDanger(
        view: PositionView,
        opponentId: Uuid,
        tile: Tile,
    ): Double {
        val danger = delegate.discardDanger(view, opponentId, tile)
        check(danger in 0.0..1.0) { "Opponent model returned discard danger $danger for $tile, outside 0 to 1" }
        return danger
    }
}
