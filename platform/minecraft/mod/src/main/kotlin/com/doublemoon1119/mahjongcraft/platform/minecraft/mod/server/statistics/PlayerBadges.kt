package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.badgeKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.displayOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.encodeItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.encodeText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.iconStack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.lastObtainedAtEpochMillis
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.rootAdvancementId
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadge
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import java.io.IOException
import java.nio.file.NoSuchFileException
import kotlin.io.path.readText
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 由玩家的進度取得徽章：不分規則的麻將分頁，以及規則登記的分頁中，已經完成的挑戰與目標類進度。
 *
 * - 線上玩家在伺服器主執行緒讀取目前的進度，離線玩家在背景讀取原版保存的進度檔。
 * - 只包含目前載入的進度。資料包移除的進度不顯示。
 *
 * @property server 這個存檔的伺服器。
 * @property displays 各規則登記的進度分頁。
 * @property dispatchers 伺服器主執行緒與讀取檔案的背景執行緒。
 */
internal class PlayerBadges(
    private val server: MinecraftServer,
    private val displays: PlayerStatisticsItemDisplayRegistry,
    private val dispatchers: CoroutineDispatchers,
) {
    /** 進度檔無法讀取的診斷。 */
    private val logger = mahjongCraftLogger(PlayerBadges::class)

    /**
     * 讀取一位玩家的徽章。
     *
     * @param playerId 玩家。
     * @param ruleModuleId 查詢的規則。沒有打過任何規則時為 null，只取得不分規則的徽章。
     * @return 徽章，沒有排列。
     */
    suspend fun read(playerId: Uuid, ruleModuleId: String?): List<StatisticsBadge> {
        val ruleRoot = ruleModuleId?.let(displays::findBadgeRoot)
        withContext(dispatchers.main) { readOnline(playerId, ruleRoot) }?.let { return it }
        val saved = withContext(dispatchers.io) { readSaved(playerId) }
        if (saved.isEmpty()) return emptyList()
        return withContext(dispatchers.main) {
            badges(ruleRoot) { id -> if (id in saved) Completion(saved[id]) else null }
        }
    }

    /**
     * 讀取線上玩家的徽章。在伺服器主執行緒呼叫。
     *
     * @param playerId 玩家。
     * @param ruleRoot 規則的進度分頁。
     * @return 徽章。玩家不在線上時為 null。
     */
    private fun readOnline(playerId: Uuid, ruleRoot: String?): List<StatisticsBadge>? {
        val player = server.playerList.getPlayer(playerId.toJavaUuid()) ?: return null
        val completed = server.advancements.allAdvancements.mapNotNull { advancement ->
            if (displayOf(advancement)?.badgeKind == null || !isShown(rootAdvancementId(server, advancement)?.toString(), ruleRoot)) return@mapNotNull null
            val progress = player.advancements.getOrStartProgress(advancement)
            if (progress.isDone) advancement.id.toString() to Completion(progress.lastObtainedAtEpochMillis) else null
        }.toMap()
        return badges(ruleRoot, completed::get)
    }

    /**
     * 讀取離線玩家保存的進度。
     *
     * @param playerId 玩家。
     * @return 已經完成的進度與時間。沒有進度檔或無法讀取時為空。
     */
    private fun readSaved(playerId: Uuid): Map<String, Long?> {
        val file = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve("$playerId.json")
        return try {
            SavedAdvancements.completed(file.readText())
        } catch (_: NoSuchFileException) {
            emptyMap()
        } catch (failure: IOException) {
            logger.warn("The saved advancements {} could not be read", file, failure)
            emptyMap()
        } catch (failure: SerializationException) {
            logger.warn("The saved advancements {} could not be read", file, failure)
            emptyMap()
        }
    }

    /**
     * 由載入的進度組成徽章。在伺服器主執行緒呼叫。
     *
     * @param ruleRoot 規則的進度分頁。
     * @param completionOf 以進度識別碼取得完成的紀錄。沒有完成時為 null。
     * @return 完成的挑戰與目標類進度。
     */
    private fun badges(ruleRoot: String?, completionOf: (String) -> Completion?): List<StatisticsBadge> {
        val registries = server.registryAccess()
        return server.advancements.allAdvancements.mapNotNull { advancement ->
            val id = advancement.id.toString()
            val completion = completionOf(id) ?: return@mapNotNull null
            val display = displayOf(advancement) ?: return@mapNotNull null
            val kind = display.badgeKind ?: return@mapNotNull null
            val root = rootAdvancementId(server, advancement)?.toString()
            if (!isShown(root, ruleRoot)) return@mapNotNull null
            StatisticsBadge(
                id = id,
                kind = kind,
                isRuleSpecific = root != GENERAL_ROOT,
                title = encodeText(display.title, registries),
                description = encodeText(display.description, registries),
                icon = encodeItem(display.iconStack, registries),
                earnedAtEpochMillis = completion.atEpochMillis,
            )
        }
    }

    /**
     * 是否顯示一個分頁的進度。
     *
     * @param root 進度所在的分頁。無法得知時為 null。
     * @param ruleRoot 規則的進度分頁。
     * @return 屬於這個規則或不分規則時為 true。
     */
    private fun isShown(root: String?, ruleRoot: String?): Boolean = root != null && (root == GENERAL_ROOT || root == ruleRoot)

    /**
     * 一項進度完成的紀錄。
     *
     * @property atEpochMillis 完成時間的 UTC 毫秒時間戳。無法得知時為 null。
     */
    private class Completion(val atEpochMillis: Long?)

    private companion object {
        /** 不分規則的麻將進度分頁。 */
        const val GENERAL_ROOT = "mahjongcraft:mahjong/root"
    }
}
