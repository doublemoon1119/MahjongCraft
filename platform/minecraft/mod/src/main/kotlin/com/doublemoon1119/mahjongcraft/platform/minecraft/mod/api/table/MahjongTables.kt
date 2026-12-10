@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.playSpaceCells
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableControllerRef
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTableSpace
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState

/**
 * 麻將桌方塊在自己的回呼中呼叫的 MahjongCraft 功能。
 *
 * 內建桌子與第三方桌子都經由這些函式開啟房間畫面與清理整局呈現，不需要繼承內建桌子類別。
 */
object MahjongTables {
    /** 記錄桌子找不到控制點等異常狀況。 */
    private val logger = mahjongCraftLogger(MahjongTables::class)

    /** MahjongCraft 初始化時提供、以伺服器世界找出這個伺服器所屬存檔（不看准入階段）的查找。初始化前為 null。 */
    @Volatile
    private var lookup: ((ServerLevel) -> WorldRuntime?)? = null

    /**
     * 右鍵桌子任何一格時呼叫，開啟房間畫面。取代方塊 `use` 的內容。
     *
     * - 客戶端一律回傳成功，讓手部動作正常顯示。
     * - 伺服器依 [MahjongTableStructureBlock] 找到控制點，確保桌子位置已登記後開啟畫面，所以剛放下的桌子也能立即開啟。
     * - 方塊所在的存檔還沒開好、正在關閉或已經關閉時，不開啟畫面，也不檢查方塊。
     *
     * @param world 方塊所在世界。
     * @param pos 被右鍵的方塊位置。
     * @param state 被右鍵的方塊狀態。
     * @param player 右鍵的玩家。
     * @return 互動的結果：
     * - [InteractionResult.SUCCESS]：在客戶端呼叫，或伺服器已找到桌子並交給房間服務開啟畫面；房間服務依目前狀態決定是否送出畫面。
     * - [InteractionResult.PASS]：方塊所在的存檔還沒開好、正在關閉或已經關閉，沒有處理。
     * - [InteractionResult.FAIL]：方塊不屬於可用的桌子。
     * @throws IllegalStateException 伺服器端呼叫時，MahjongCraft 還沒完成初始化。
     */
    fun interact(
        world: Level,
        pos: BlockPos,
        state: BlockState,
        player: Player,
    ): InteractionResult {
        if (world.isClientSide) return InteractionResult.SUCCESS
        val level = world as? ServerLevel ?: return InteractionResult.FAIL
        val services = requireLookup()(level)?.takeIf { it.admits(WorldEntryKind.BUSINESS) }?.services
        if (services == null) {
            logger.trace("Ignored interaction with Mahjong table block at {}: no world runtime is ready", pos)
            return InteractionResult.PASS
        }
        val serverPlayer = player as? ServerPlayer ?: return InteractionResult.FAIL
        val structure = state.block as? MahjongTableStructureBlock ?: return InteractionResult.FAIL
        val controllerPos = structure.mahjongTableControllerPos(world, pos, state) ?: return InteractionResult.FAIL
        val table = MahjongTableLookup.find(world, controllerPos)
        if (table == null) {
            logger.warn("Rejected interaction with Mahjong table block at {}: no controller at {}", pos, controllerPos)
            return InteractionResult.FAIL
        }
        services.tableLocationValidation.ensureRegistered(level, table)
        services.roomService.openRoomScreen(table, serverPlayer)
        return InteractionResult.SUCCESS
    }

    /**
     * 控制方塊被取代或拆除時呼叫，清理這張桌子的整局呈現並交由 MahjongCraft 處理其房間或對局。
     *
     * 必須在控制方塊的方塊實體仍存在時呼叫，例如方塊 `onRemove` 中呼叫 `super` 之前。同一次移除只呼叫一次。
     *
     * - 客戶端呼叫不做任何事。
     * - 就緒時清理：清除世界中的呈現、登記位置並排入權威清理。
     * - 過期副本：同一個 UUID 的桌子已登記在別的位置時（例如以複製工具複製桌子），被移除的這張只清除只屬於它的世界實體，
     *   不登記位置也不排入權威清理，登記在別處的那張桌子不受影響。就緒與停止時都一樣。
     * - 停止時只清世界：存檔已開始停止、而且這次開啟的權威資料已成功載入時，只清除這張桌子在世界中的實體；權威狀態不動，
     *   留給下一次開啟的桌位驗證收斂（需要位置索引仍有這張桌子，並載入它所在的區塊）。判斷過期副本用的位置索引在解除後
     *   改用解除當下的快照；沒有可用的位置索引時不清除。
     * - 略過：存檔還沒就緒、停止時權威資料沒有成功載入、已經清理或沒有開啟時，記錄一則 debug 訊息，不做清理。
     *
     * @param world 控制方塊所在世界。
     * @param controllerPos 控制方塊位置。
     * @throws IllegalStateException 伺服器端呼叫時，MahjongCraft 還沒完成初始化。
     */
    fun onControllerRemoved(
        world: Level,
        controllerPos: BlockPos,
    ) {
        if (world !is ServerLevel) return
        val runtime = requireLookup()(world)
        val stopping = runtime?.admission == WorldAdmission.STOPPING && runtime.authorityLoaded
        if (runtime == null || !(runtime.admits(WorldEntryKind.BUSINESS) || stopping)) {
            logger.debug("Skipped Mahjong table removal at {}: no world runtime is ready", controllerPos)
            return
        }
        // 舊控制點的方塊實體在 super.onRemove 之前仍在，由它取得桌子 UUID。
        val table = MahjongTableLookup.find(world, controllerPos)
        if (table == null) {
            logger.warn("Skipped Mahjong table removal at {}: no controller block entity", controllerPos)
            return
        }
        if (stopping) {
            runtime.services.replacedTableWorldCleanup.clear(world, table.tableId, table.pos)
        } else {
            runtime.services.tableLifecycle.onBlockReplaced(world, TableControllerRef(table.tableId, table.pos.immutable()))
        }
    }

    /**
     * 列出必須保持空著的擺牌層：控制方塊上方一格、以其為中心的 3×3。
     *
     * 牌、牌牆、骰子、桌面物件與選牌確認都在這一層。桌子自己的方塊可以進入這一層（例如桌緣），含水時也一樣，
     * 但不能擋住擺牌。其他方塊或流體會讓等待中的房間無法開局。
     *
     * @param controllerPos 控制方塊位置。
     * @return 擺牌層的 9 個方塊位置。
     */
    fun playSpaceCells(controllerPos: BlockPos): List<BlockPos> = MahjongTableSpace.playSpaceCells(controllerPos)

    /**
     * 由 MahjongCraft 初始化時提供查找。伺服器端的回呼以方塊所在的世界找出這個伺服器所屬的存檔，再依它的准入階段決定處理。
     *
     * @param lookup 以伺服器世界找出這個伺服器所屬存檔的查找，不看准入階段。
     */
    internal fun install(lookup: (ServerLevel) -> WorldRuntime?) {
        this.lookup = lookup
    }

    /** @return 已安裝的查找。MahjongCraft 尚未初始化時拋出例外。 */
    private fun requireLookup(): (ServerLevel) -> WorldRuntime? = checkNotNull(lookup) { "MahjongCraft has not initialized its table services yet" }
}
