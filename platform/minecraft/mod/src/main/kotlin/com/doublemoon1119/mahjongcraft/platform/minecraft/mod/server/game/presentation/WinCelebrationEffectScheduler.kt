package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.MahjongVisualEffectKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.DecisionTimerScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinCelebrationEffectSteps
import net.minecraft.server.level.ServerLevel
import kotlin.random.Random
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 胡牌慶祝視覺 entity 的排程器，結構比照 [DecisionTimerScheduler]，用伺服器 tick 結束事件驅動程序內收尾任務。
 *
 * - [schedule] 當下就在胡牌張位置生成 [WinCelebrationEffectEntity]。entity 自己依絕對時間等待開始、跟隨目標與到期，
 *   不使用無法精確控制尺寸的原版粒子。
 * - 每個任務記下擁有者：所屬場次與表演識別碼。一炮多響時多位贏家各自呼叫 [schedule]，找到同一張胡牌張實體；
 *   以（場次、實體 UUID）去重，只有第一次呼叫生成 entity。不同場次的同一個邏輯牌識別碼是不同的實體，各自生成。
 * - 每個 tick 結束時，到期的任務與表演識別碼已無效（換場、回到等待室或被作廢）的任務一樣收尾：移除效果並呼叫一次
 *   [Task.onComplete]。
 * - [cancel] 以擁有者為範圍：指定場次時只取消那一場的任務；完成回呼只作用於被取消的那幾筆。
 * - entity 保存目標 UUID 並持續跟隨，排程時自摸牌還沒完成重排與倒牌也不會記住舊位置。
 * - 排程任務只存在記憶體。效果 entity 持久化效果 key、目標、seed 與絕對起訖時間，開始前重載世界也能依原時間軸播放。
 * - 呼叫端提供的 [Task.onComplete] 是程序內資源清理回呼，無法序列化。正式對局不依賴它。
 *   debug 指令在重啟期間中斷時，臨時牌依一般 entity 保存規則留在世界中。
 *
 * @property spawnGateway 生成慶祝效果 entity。
 * @property activeTablePresentations 判斷任務的表演識別碼是否仍有效。
 */
class WinCelebrationEffectScheduler(
    private val spawnGateway: EntitySpawnGateway,
    private val activeTablePresentations: ActiveTablePresentations,
) {
    /** 記錄胡牌張 entity 找不到而略過效果的 logger。 */
    private val logger = mahjongCraftLogger(WinCelebrationEffectScheduler::class)

    /** 待開始／進行中的任務。 */
    private val tasks = OwnedEffectTasks<Task> { task ->
        task.effect.discard()
        task.onComplete?.invoke()
    }

    /**
     * 排定新的效果 entity。同一場相同胡牌張的既有任務尚未收尾時直接忽略，胡牌張 entity 找不到時記錄警告並略過。
     *
     * @param world 胡牌張所在的世界。
     * @param tableId 觸發慶祝效果的牌桌識別碼。
     * @param matchId 效果所屬的場次。debug 預覽傳一個不存在的場次。
     * @param tiles 依牌識別碼找桌上的牌實體。
     * @param presentationKey 效果所屬的表演識別碼，見 [ActiveTablePresentations]。
     * @param targetTileId 效果跟隨的胡牌張識別碼。
     * @param startGameTime 效果時間軸的絕對起始 game time。
     * @param endGameTime 效果到期的絕對 game time，必須晚於起始時間。
     * @param onComplete 任務收尾時額外呼叫一次的程序內動作。debug 指令用來移除臨時牌。
     * @param onSpawned 這次呼叫確實生成效果 entity 之後立即呼叫。重複、找不到胡牌張或生成被拒時不呼叫。
     */
    fun schedule(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        tiles: TileEntityLookup,
        presentationKey: Uuid,
        targetTileId: Uuid,
        startGameTime: Long,
        endGameTime: Long,
        onComplete: (() -> Unit)? = null,
        onSpawned: () -> Unit = {},
    ) {
        require(endGameTime > startGameTime) { "Win celebration effect end time must be after start time" }
        val tile = tiles.find(targetTileId)
        if (tile == null) {
            logger.warn("Win celebration effect skipped on table {}: winning tile entity {} is missing", tableId, targetTileId)
            return
        }
        val targetEntityId = tile.uuid.toKotlinUuid()
        val effect = WinCelebrationEffectEntity(type = ModEntities.winCelebrationEffect, world = world).apply {
            bindPresentation(presentationKey)
            configure(
                tableId = tableId,
                effectKey = MahjongVisualEffectKeys.WIN_CELEBRATION,
                targetEntityId = targetEntityId,
                animationSeed = Random.nextLong(),
                startGameTime = startGameTime,
                endGameTime = endGameTime,
            )
            WinCelebrationEffectSteps.sounds(startGameTime).forEach { enqueue(step = it) }
            placeAt(tile.x, tile.y, tile.z, 0.0f, 0.0f)
        }
        val key = OwnedEffectTasks.Key(tableId = tableId, matchId = matchId, targetEntityId = targetEntityId)
        val task = Task(
            world = world,
            presentationKey = presentationKey,
            endGameTime = endGameTime,
            onComplete = onComplete,
            effect = effect,
        )
        if (!tasks.add(key, task)) return
        if (spawnGateway.spawn(world, effect, "win-celebration-effect", tableId)) {
            onSpawned()
        } else {
            tasks.remove(key, task)
        }
    }

    /**
     * 取消桌子的待播放／播放中效果並立即移除其世界實體。
     *
     * @param tableId 要取消效果的牌桌識別碼。
     * @param matchId 只取消這一場的效果。null 時取消這張桌子的全部效果。
     */
    fun cancel(tableId: Uuid, matchId: Uuid? = null) {
        tasks.finishWhere { key, _ -> key.tableId == tableId && (matchId == null || key.matchId == matchId) }
    }

    /**
     * 登記每 tick 一次的效果排程驅動。只能呼叫一次。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd {
            if (tasks.isEmpty()) return@onServerTickEnd
            tasks.finishWhere { key, task -> task.world.gameTime >= task.endGameTime || !activeTablePresentations.isActive(key.tableId, task.presentationKey) }
        }
    }

    /**
     * 單一胡牌張的排程與已生成效果 entity。
     *
     * @property world 效果 entity 所在的世界。
     * @property presentationKey 效果所屬的表演識別碼。
     * @property endGameTime 效果到期的絕對 game time。
     * @property onComplete 收尾時呼叫的程序內回呼。
     * @property effect 此任務生成的效果 entity。
     */
    private data class Task(
        val world: ServerLevel,
        val presentationKey: Uuid,
        val endGameTime: Long,
        val onComplete: (() -> Unit)? = null,
        val effect: WinCelebrationEffectEntity,
    )
}
