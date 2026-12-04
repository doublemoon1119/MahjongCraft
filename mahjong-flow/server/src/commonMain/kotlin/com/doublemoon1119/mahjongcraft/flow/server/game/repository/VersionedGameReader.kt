package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import kotlin.uuid.Uuid

/** 包裝其他倉庫或測試用的內部 [GameRepository] 實作提供的版本讀取，供流程以版本作為中止依據。[GameRepositoryImpl] 直接提供。 */
internal interface VersionedGameReader {
    /**
     * 同一刻讀取場地的完整權威對局與它的版本。
     *
     * @param gameId 場地。
     * @return 對局與版本。
     */
    suspend fun getGameVersioned(gameId: Uuid): VersionedGame
}

/**
 * 同一刻讀取場地的完整權威對局與它的版本，見 [VersionedGameReader]。
 *
 * @param gameId 場地。
 * @return 對局與版本。
 * @throws IllegalStateException 這個倉庫沒有提供版本讀取時。協調器與本局收尾用例需要版本讀取，注入的倉庫必須是
 *   [GameRepositoryImpl] 或提供 [VersionedGameReader] 的包裝。
 */
internal suspend fun GameRepository.getGameVersioned(gameId: Uuid): VersionedGame = getGameVersionedOrNull(gameId) ?: error("${this::class.simpleName} does not provide versioned reads")

/**
 * 同 [getGameVersioned]，這個倉庫沒有提供版本讀取時回傳 null，供可以退回值比對的呼叫端使用。
 *
 * @param gameId 場地。
 * @return 對局與版本。沒有提供版本讀取時為 null。
 */
internal suspend fun GameRepository.getGameVersionedOrNull(gameId: Uuid): VersionedGame? = when (this) {
    is GameRepositoryImpl -> readVersioned(gameId)
    is VersionedGameReader -> getGameVersioned(gameId)
    else -> null
}
