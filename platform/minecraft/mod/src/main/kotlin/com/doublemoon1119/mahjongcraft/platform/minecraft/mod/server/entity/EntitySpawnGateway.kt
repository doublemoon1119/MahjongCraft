package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.LoadedManagedEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.managedVenueOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import java.util.concurrent.atomic.AtomicReference
import kotlin.uuid.Uuid

/**
 * Minecraft entity 正式生成的單一入口。在觸碰 world 的 entity index 前確認目前位於 server thread，
 * 並在失敗時保留桌面、entity、執行緒與既有 mutation 的診斷上下文。
 *
 * - 受管理的實體在加入世界之前蓋上所屬場地的重建標記（[TableActivations.spawnStamp]），見 [LoadedManagedEntities]。
 *
 * @property refusals 開發工具登記的生成失敗條件。被拒絕的生成回報失敗，不加入世界。
 * @property activations 場地的重建標記。
 */
class EntitySpawnGateway(
    private val refusals: EntitySpawnRefusals,
    private val activations: TableActivations,
) {
    /** 記錄生成失敗與識別碼衝突的診斷。 */
    private val logger = mahjongCraftLogger(EntitySpawnGateway::class)

    /** 目前正在生成的實體上下文。為 null 時可開始下一次生成。 */
    private val activeSpawn = AtomicReference<SpawnContext?>()

    /**
     * 只在 server thread 上檢查 UUID collision，然後原樣回傳或重拋 [ServerLevel.addFreshEntity] 結果。
     * 先確認沒有並行或重入的生成，再詢問 [EntitySpawnRefusals]；結束這次生成之前把結果交給 [EntitySpawnRefusals.spawnCompleted]。
     *
     * @param world 目標 server 世界。
     * @param entity 要生成的 entity。
     * @param source 供失敗診斷使用的生成來源識別。
     * @param tableId 所屬麻將桌。不屬於任何麻將桌的 entity（例如麻將凳的座位）為 null。
     * @return 世界生成實體的結果。失敗或被開發工具拒絕時回傳 false 並記錄警告。
     * @throws IllegalStateException 不在伺服器主執行緒，或存在並行／重入的生成工作。
     */
    fun spawn(world: ServerLevel, entity: Entity, source: String, tableId: Uuid?): Boolean {
        val serverIsOnThread = world.server.isSameThread
        val context = "source=$source tableId=${tableId ?: "none"} entity=${entity.javaClass.name} id=${entity.id} " +
            "uuid=${entity.uuid} thread=${Thread.currentThread().name} serverIsOnThread=$serverIsOnThread " +
            "world=${world.dimension().keyId}"
        check(serverIsOnThread) { "Entity spawn attempted off server thread: $context" }
        val spawnContext = SpawnContext(source, tableId, entity.id, entity.uuid.toString(), Thread.currentThread().name)
        val existingSpawn = activeSpawn.get()
        check(activeSpawn.compareAndSet(null, spawnContext)) {
            "Concurrent or reentrant entity spawn detected: requested=[$context] active=[$existingSpawn]"
        }
        return try {
            val spawned = if (refusals.refuses(source, tableId, entity)) {
                logger.warn("Entity spawn refused by a development hook: {}", context)
                false
            } else {
                val collision = world.getEntity(entity.uuid)
                if (collision != null) {
                    logger.warn("Entity UUID collision before spawn: {} existing={} existingId={}", context, collision.javaClass.name, collision.id)
                }
                managedVenueOf(entity)?.let(activations::spawnStamp)?.let(entity::addTag)
                val added = world.addFreshEntity(entity)
                if (!added) logger.warn("Entity spawn returned false: {}", context)
                added
            }
            refusals.spawnCompleted(source, tableId, entity, spawned)
            spawned
        } catch (throwable: Throwable) {
            logger.error("Entity spawn threw: {}", context, throwable)
            throw throwable
        } finally {
            if (!activeSpawn.compareAndSet(spawnContext, null)) {
                logger.error(
                    "Entity spawn diagnostic state changed unexpectedly: completed={} active={}",
                    spawnContext,
                    activeSpawn.get(),
                )
            }
        }
    }

    /**
     * 一次進行中實體生成的診斷資料。
     *
     * @property source 生成來源識別碼。
     * @property tableId 所屬麻將桌。非牌桌實體為 null。
     * @property entityId 實體的執行期數字識別碼。
     * @property entityUuid 實體 UUID 字串。
     * @property threadName 發起生成的執行緒名稱。
     */
    private data class SpawnContext(
        val source: String,
        val tableId: Uuid?,
        val entityId: Int,
        val entityUuid: String,
        val threadName: String,
    )
}
