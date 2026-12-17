package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

/**
 * 保存策略識別碼與建立函式。登記時不建立策略，每次解析時建立獨立實例。
 *
 * @property key 策略的 namespaced 識別碼。
 * @property factory 每次解析策略時建立獨立實例的工廠，收到平台提供給策略的執行期服務。可能被不同對局同時呼叫，
 *   所以必須能跨執行緒使用。
 */
data class MahjongAiStrategyDefinition(
    val key: String,
    val factory: (AiStrategyServices) -> MahjongAiStrategy,
)
