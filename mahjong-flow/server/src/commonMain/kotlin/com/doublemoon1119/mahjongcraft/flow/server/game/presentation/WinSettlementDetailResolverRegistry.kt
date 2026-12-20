package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.internal.toPublicFaceView
import kotlin.uuid.Uuid
/**
 * 以完整規則模組 ID 登記、bootstrap 後凍結的胡牌詳情解析器。擴充只透過 [WinSettlementDetailResolverRegistrar] 登記。
 *
 * 解析器或回傳欄位驗證的可隔離失敗不中止對局：回報給 [failureReporter]，解析結果改為 null，由呼叫端以空詳情繼續。
 * 解析器是同步呼叫，丟出的取消例外也一樣隔離。其他不可隔離的失敗原樣往外傳。
 *
 * @property componentRegistry 將詳情中的牌值投影為公開牌面。
 * @property failurePolicy 判斷解析器丟出的失敗能否隔離。
 * @property failureReporter 接收已隔離的解析失敗。
 */
class WinSettlementDetailResolverRegistry(
    private val componentRegistry: ComponentRegistry,
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureReporter: WinSettlementDetailFailureReporter,
) : WinSettlementDetailResolverRegistrar {
    /** 以完整規則模組識別碼索引的詳情解析器。 */
    private val resolvers = linkedMapOf<String, WinSettlementDetailResolver>()

    /** 目前已登記規則模組 ID 的快照。 */
    override val registrationKeys: Set<String> get() = resolvers.keys.toSet()

    /** 是否已禁止後續註冊。 */
    override var isFrozen: Boolean = false
        private set

    /**
     * 登記指定規則模組的胡牌詳情解析器。
     *
     * @param definition 規則模組識別碼與胡牌詳情解析器的完整註冊定義。
     * @throws IllegalStateException registry 已凍結時拋出。
     * @throws IllegalArgumentException 識別碼格式無效或識別碼已被登記時拋出。
     */
    override fun register(definition: WinSettlementDetailResolverDefinition) {
        check(!isFrozen) { "Win settlement detail resolver registry is frozen" }
        NamespacedId.requireValid(definition.ruleModuleId) { "Rule module ID must be namespaced: ${definition.ruleModuleId}" }
        require(definition.ruleModuleId !in resolvers) { "Duplicate win settlement detail resolver: ${definition.ruleModuleId}" }
        resolvers[definition.ruleModuleId] = definition.resolver
    }

    /**
     * 解析指定規則模組的一般胡牌詳情。
     *
     * @param ruleModuleId 欲查詢的規則模組識別碼。
     * @param state 胡牌成立時的權威桌況。
     * @param winnerId 這筆詳情所屬的贏家。
     * @param responsiblePlayerId 單獨付款的玩家。由其他玩家一起付款時為 null。
     * @param handValue 已完成計算的胡牌結果。
     * @return 規則解析器產生的詳情欄位。沒有對應解析器時為空清單，解析失敗時為 null。
     */
    fun resolve(
        ruleModuleId: String,
        state: TableState,
        winnerId: Uuid,
        responsiblePlayerId: Uuid?,
        handValue: HandValueResult,
    ): List<WinSettlementDetailField>? {
        val resolver = resolvers[ruleModuleId] ?: return emptyList()
        return isolated(ruleModuleId, winnerId) {
            resolver.resolve(state, winnerId, responsiblePlayerId, handValue, publicFace(ruleModuleId, state))
        }
    }

    /**
     * 解析指定規則模組的特殊胡牌等價結果詳情。
     *
     * @param ruleModuleId 欲查詢的規則模組識別碼。
     * @param state 特殊結果成立時的權威桌況。
     * @param outcome 欲解析的特殊回合結果。
     * @return 規則解析器產生的詳情欄位。沒有對應解析器或不支援此結果時為空清單，解析失敗時為 null。
     */
    fun resolveSpecialOutcome(ruleModuleId: String, state: TableState, outcome: ResolvedRoundOutcome): List<WinSettlementDetailField>? {
        val resolver = resolvers[ruleModuleId] ?: return emptyList()
        return isolated(ruleModuleId, winnerId = null) {
            resolver.resolveSpecialOutcome(state, outcome, publicFace(ruleModuleId, state)).orEmpty()
        }
    }

    /**
     * 執行一次解析並驗證回傳欄位。可隔離的失敗回報後回傳 null。
     *
     * @param ruleModuleId 解析器所屬規則。
     * @param winnerId 解析的贏家。不分贏家時為 null。
     * @param resolve 呼叫解析器。
     * @return 驗證過的詳情欄位。解析失敗時為 null。
     */
    private fun isolated(
        ruleModuleId: String,
        winnerId: Uuid?,
        resolve: () -> List<WinSettlementDetailField>,
    ): List<WinSettlementDetailField>? = try {
        resolve().also { fields ->
            require(fields.map(WinSettlementDetailField::id).distinct().size == fields.size) { "Duplicate win settlement detail field IDs" }
        }
    } catch (cause: Throwable) {
        if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
        try {
            failureReporter.detailsFailed(ruleModuleId, winnerId, cause)
        } catch (reportFailure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(reportFailure)) throw reportFailure
        }
        null
    }

    /**
     * 建立以公共讀取者投影牌值的轉換，不產生局內身分。
     *
     * @param ruleModuleId 產生詳情的規則。
     * @param state 結算時的權威桌況。
     * @return 牌值到公開牌面的轉換。
     */
    private fun publicFace(ruleModuleId: String, state: TableState): (TileValue) -> TileFaceView = { value -> value.toPublicFaceView(ruleModuleId, state, componentRegistry) }

    /** 凍結 registry，禁止後續註冊新的解析器。 */
    fun freeze() {
        isFrozen = true
    }
}
