package com.doublemoon1119.mahjongcraft.flow.server.room

import com.doublemoon1119.mahjongcraft.ai.AiStrategyAvailability
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 判斷房間的 AI 能使用哪些策略。策略可以只適用部分規則。
 *
 * @property registry 已登記的策略。
 * @property ruleModuleIdOf 依規則設定取得規則模組識別碼。
 */
class RoomAiStrategies(
    private val registry: MahjongAiStrategyRegistry,
    private val ruleModuleIdOf: (MahjongRuleConfig) -> String,
) {
    /**
     * 以規則模組登記中心判斷設定屬於哪條規則。
     *
     * @param registry 已登記的策略。
     * @param moduleRegistry 已登記的規則模組。
     */
    constructor(registry: MahjongAiStrategyRegistry, moduleRegistry: MahjongModuleRegistry) : this(
        registry = registry,
        ruleModuleIdOf = { config -> moduleRegistry.getModule(config).id },
    )

    /**
     * 取得使用 [ruleConfig] 的房間中，沒有指定策略的 AI 使用的策略。
     *
     * @param ruleConfig 房間的規則設定。
     * @return 規則的預設策略。
     */
    fun defaultKeyFor(ruleConfig: MahjongRuleConfig): String = registry.defaultKeyFor(ruleModuleIdOf(ruleConfig))

    /**
     * 檢查 AI 能不能在使用 [ruleConfig] 的房間選用 [key]。
     *
     * @param roomId 錯誤指向的房間。
     * @param ruleConfig 房間的規則設定。
     * @param key 要選用的策略。
     * @return 不能選用的原因。可以選用時為 null。
     */
    fun rejectionOf(roomId: Uuid, ruleConfig: MahjongRuleConfig, key: String): RoomError? = when (registry.availabilityOf(key, ruleModuleIdOf(ruleConfig))) {
        AiStrategyAvailability.AVAILABLE -> null
        AiStrategyAvailability.NOT_FOR_RULE -> RoomError.AiStrategyNotForRule(roomId)
        AiStrategyAvailability.UNKNOWN -> RoomError.UnknownAiStrategy(roomId)
    }

    /**
     * 找出不適用 [ruleConfig] 而必須改用這條規則預設策略的 AI。
     *
     * 沒有登記的策略不更換：提供它的模組可能只是暫時沒有安裝，對局中會先由預設策略代替。
     *
     * @param ruleConfig 房間或對局的規則設定。
     * @param keysByPlayerId 各 AI 目前的策略。
     * @return 必須更換的 AI，依 [keysByPlayerId] 的順序排列。
     */
    fun replacementsFor(ruleConfig: MahjongRuleConfig, keysByPlayerId: Map<Uuid, String>): List<AiStrategyReplacement> {
        if (keysByPlayerId.isEmpty()) return emptyList()
        val ruleModuleId = ruleModuleIdOf(ruleConfig)
        val defaultKey = registry.defaultKeyFor(ruleModuleId)
        return keysByPlayerId
            .filterValues { key -> registry.availabilityOf(key, ruleModuleId) == AiStrategyAvailability.NOT_FOR_RULE }
            .map { (playerId, key) -> AiStrategyReplacement(playerId, previousKey = key, newKey = defaultKey) }
    }

    /**
     * 讀檔時把房間與對局中不適用規則的策略換成規則的預設策略。存檔之後，策略適用的規則可能因模組更新而改變。
     *
     * 牌譜記錄的是當時使用的策略，不更換。
     *
     * @param state 讀到的權威狀態。
     * @return 每位 AI 的策略都適用規則的權威狀態。沒有需要更換的 AI 時為 [state] 本身。
     */
    fun withUsableStrategies(state: AuthoritativeStateSnapshot): AuthoritativeStateSnapshot {
        val rooms = state.rooms.mapValues { (_, room) ->
            val replacements = replacementsFor(room.gameConfig.ruleConfig, room.aiPlayerStrategyKeys)
            if (replacements.isEmpty()) room else room.copy(aiPlayerStrategyKeys = room.aiPlayerStrategyKeys + replacements.newKeys())
        }
        val games = state.games.mapValues { (_, game) ->
            val replacements = replacementsFor(game.tableState.config, game.aiPlayerStrategyKeys)
            if (replacements.isEmpty()) game else game.copy(aiPlayerStrategyKeys = game.aiPlayerStrategyKeys + replacements.newKeys())
        }
        return if (rooms == state.rooms && games == state.games) state else state.copy(rooms = rooms, games = games)
    }
}

/**
 * 更換後各 AI 使用的策略。
 *
 * @receiver 要套用的更換。
 * @return 以玩家識別碼索引的新策略。
 */
internal fun List<AiStrategyReplacement>.newKeys(): Map<Uuid, String> = associate { it.playerId to it.newKey }
