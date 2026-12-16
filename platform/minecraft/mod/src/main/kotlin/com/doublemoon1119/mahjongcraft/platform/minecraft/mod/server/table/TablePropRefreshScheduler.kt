package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ServerThreadGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropSearchArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel

/**
 * 在桌子及其規則物件搜尋範圍的 chunk 都可用後，交出桌面物件重擺的請求。
 *
 * - 取出時先丟棄提出者已不是場地目前場次的擁有者請求並退休它們的債務，剩下的合併請求交給發布端，見
 *   [TablePropRestoration.claimRequest]。
 * - 不強制載入 chunk。實體尚未載入時原樣放回、下一個 tick 再試；這是等搜尋範圍就緒的唯一重新排入處。
 * - 已移除索引或世界的請求捨棄。
 * - 每個 tick 先交出待重擺債務的請求，見 [TablePropRestoration.requestDueRepaints]，所以捨棄的請求下一個 tick 會再交出。
 *
 * @property queue 重擺請求。
 * @property locations 桌子的最後已知位置索引。
 * @property tableProps 取出請求時核對場次並退休過時的債務。
 * @property publisher 在效果區段內執行重擺的 publisher。
 */
class TablePropRefreshScheduler(
    private val queue: TablePropRefreshQueue,
    private val locations: TableLocationRegistry,
    private val tableProps: TablePropRestoration,
    private val publisher: ServerThreadGamePresentationPublisher,
) {
    /** 目前接收刷新的伺服器 session。 */
    private var activeServer: MinecraftServer? = null

    /**
     * 註冊伺服器 tick 與 session 生命週期。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd { server ->
            if (activeServer === server) drain(server)
        }
    }

    /**
     * 開始新的伺服器 session。
     *
     * @param server 要接收刷新的伺服器。
     */
    fun startSession(server: MinecraftServer) {
        activeServer = server
    }

    /** 停止新的刷新請求並讓舊 session 的 tick 不再消費佇列。 */
    fun stopSession() {
        activeServer = null
    }

    /**
     * 在目前 tick 消費已可安全呈現的桌子。
     *
     * @param server 目前伺服器。
     */
    private fun drain(server: MinecraftServer) {
        tableProps.requestDueRepaints(server)
        queue.drain(server).forEach { drained ->
            val request = tableProps.claimRequest(drained) ?: return@forEach
            val entry = locations.get(request.tableId) ?: return@forEach
            val world = resolveWorld(server, entry.location.dimensionId) ?: return@forEach
            if (!TablePropSearchArea.entitiesLoaded(world, BlockPos(entry.location.x, entry.location.y, entry.location.z))) {
                queue.requeue(server, request)
                return@forEach
            }
            publisher.refreshTableProps(request)
        }
    }

    /** 取得桌子所在的已載入世界。 */
    private fun resolveWorld(server: MinecraftServer, dimensionId: String): ServerLevel? {
        val id = ResourceLocation.tryParse(dimensionId) ?: return null
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, id))
    }
}
