package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 由桌子位置索引解析桌子所在的世界與麻將桌方塊實體，確認桌子身分。
 *
 * @property tableLocationRegistry 麻將桌最後已知位置索引。
 */
class TableContextResolver(
    private val tableLocationRegistry: TableLocationRegistry,
) {
    /** 解析失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(TableContextResolver::class)

    /**
     * 在伺服器主執行緒解析位置、世界、水平朝向及對應的麻將桌方塊實體。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 用來查詢位置並驗證桌子身分的識別碼。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @return 完整的桌子情境。任何必要資料缺失或身分不符時記錄警告並回傳 null。
     */
    fun resolve(server: MinecraftServer, gameId: Uuid, methodName: String): ResolvedTableContext? {
        val location = tableLocationRegistry.get(gameId)?.location
        if (location == null) {
            logger.warn("Skipped a table presentation for game {} because the table location is not recorded (step: {})", gameId, methodName)
            return null
        }
        val world = resolveWorld(server, location)
        if (world == null) {
            logger.warn("Skipped a table presentation for game {} because the world of the table at {} is unavailable (step: {})", gameId, location, methodName)
            return null
        }
        val controllerPos = BlockPos(location.x, location.y, location.z)
        val table = MahjongTableLookup.find(world, controllerPos, gameId)
        if (table == null) {
            logger.warn("Skipped a table presentation for game {} because the table at {} is missing or belongs to another game (step: {})", gameId, controllerPos, methodName)
            return null
        }
        return ResolvedTableContext(world, location, table.facing, table.state)
    }

    /**
     * 由維度識別碼查詢伺服器的世界。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param location 提供維度識別碼的桌子位置。
     * @return 對應世界。識別碼無效或世界未載入時為 null。
     */
    fun resolveWorld(server: MinecraftServer, location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return server.getLevel(worldKey)
    }
}
