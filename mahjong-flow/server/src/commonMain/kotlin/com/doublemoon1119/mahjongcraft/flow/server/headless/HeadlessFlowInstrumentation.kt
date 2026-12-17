package com.doublemoon1119.mahjongcraft.flow.server.headless

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl

/**
 * 包裝 [HeadlessFlowSession] 部分元件的量測接點，例如累計 AI 思考耗時。預設全部原樣使用。
 */
interface HeadlessFlowInstrumentation {
    /**
     * 包裝 AI 讀取局面的觀看政策。
     *
     * @param policy 正式的觀看政策。
     * @return AI 實際使用的政策。
     */
    fun aiVisibilityPolicy(policy: GameVisibilityPolicy): GameVisibilityPolicy = policy

    /**
     * 包裝 AI 解析策略的登記。
     *
     * @param registry 執行環境登記的策略。
     * @return AI 實際使用的策略登記。
     */
    fun aiStrategies(registry: MahjongAiStrategyRegistry): MahjongAiStrategyRegistry = registry

    /**
     * 包裝流程協調器讀寫對局與提交 AI 決策的倉庫。
     *
     * @param repository 正式的對局倉庫。
     * @return 協調器實際使用的倉庫，必須把每次讀寫交給 [repository]。
     */
    fun coordinatorRepository(repository: GameRepositoryImpl): GameRepository = repository

    /** 不做任何包裝的預設值。 */
    companion object {
        /** 全部原樣使用。 */
        val NONE: HeadlessFlowInstrumentation = object : HeadlessFlowInstrumentation {}
    }
}
