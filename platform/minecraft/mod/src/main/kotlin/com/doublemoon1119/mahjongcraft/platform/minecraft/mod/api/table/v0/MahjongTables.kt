package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.TableControllerRef
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.playSpaceCells
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.MahjongTableSpace
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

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
    private var lookup: ((ServerLevel) -> MahjongTableWorld?)? = null

    /** MahjongCraft 初始化時提供、判斷並處理點在桌面局況面板上的點擊。初始化前一律當作沒有點到。 */
    @Volatile
    private var statusPanelClick: (Level, BlockPos, Vec3) -> Boolean = { _, _, _ -> false }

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
     * - [InteractionResult.FAIL]：方塊不屬於可用的桌子，包含存檔資料讀不懂的桌子。
     * @throws IllegalStateException 伺服器端呼叫時，MahjongCraft 還沒完成初始化。
     */
    fun interact(
        world: Level,
        pos: BlockPos,
        state: BlockState,
        player: Player,
    ): InteractionResult = interactAt(world, pos, state, player, hit = null)

    /**
     * 與另一個 [interact] 相同，另外支援桌面中央的局況面板：對局中點在面板上時切換面板的頁面，不開啟房間畫面。
     *
     * 桌面高度與內建桌子相同、對局會顯示局況面板的桌子應使用這一個。
     *
     * @param world 方塊所在世界。
     * @param pos 被右鍵的方塊位置。
     * @param state 被右鍵的方塊狀態。
     * @param player 右鍵的玩家。
     * @param hit 點擊的位置。
     * @return 互動的結果。點在面板上時為 [InteractionResult.SUCCESS]，其他情況與另一個 [interact] 相同。
     */
    fun interact(
        world: Level,
        pos: BlockPos,
        state: BlockState,
        player: Player,
        hit: BlockHitResult,
    ): InteractionResult = interactAt(world, pos, state, player, hit)

    /**
     * 處理右鍵桌子。
     *
     * @param world 方塊所在世界。
     * @param pos 被右鍵的方塊位置。
     * @param state 被右鍵的方塊狀態。
     * @param player 右鍵的玩家。
     * @param hit 點擊的位置。呼叫端沒有提供時為 null，不判斷面板。
     * @return 互動的結果。
     */
    private fun interactAt(
        world: Level,
        pos: BlockPos,
        state: BlockState,
        player: Player,
        hit: BlockHitResult?,
    ): InteractionResult {
        val clickedPanel = hit != null &&
            (state.block as? MahjongTableStructureBlock)?.mahjongTableControllerPos(world, pos, state)
                ?.let { controllerPos -> statusPanelClick(world, controllerPos, hit.location) } == true
        if (clickedPanel || world.isClientSide) return InteractionResult.SUCCESS
        val level = world as? ServerLevel ?: return InteractionResult.FAIL
        val tables = requireLookup()(level)?.takeIf { it.admits(WorldEntryKind.BUSINESS) }
        if (tables == null) {
            logger.trace("Ignored interaction with Mahjong table block at {}: no world runtime is ready", pos)
            return InteractionResult.PASS
        }
        val serverPlayer = player as? ServerPlayer ?: return InteractionResult.FAIL
        val structure = state.block as? MahjongTableStructureBlock ?: return InteractionResult.FAIL
        val controllerPos = structure.mahjongTableControllerPos(world, pos, state) ?: return InteractionResult.FAIL
        if (MahjongTableLookup.isUnreadable(world, controllerPos)) {
            logger.warn("Rejected interaction with Mahjong table block at {}: the controller at {} has unreadable data", pos, controllerPos)
            return InteractionResult.FAIL
        }
        val table = MahjongTableLookup.find(world, controllerPos)
        if (table == null) {
            logger.warn("Rejected interaction with Mahjong table block at {}: no controller at {}", pos, controllerPos)
            return InteractionResult.FAIL
        }
        tables.openRoomScreen(level, table, serverPlayer)
        return InteractionResult.SUCCESS
    }

    /**
     * 控制方塊被取代或拆除時呼叫，清理這張桌子的整局呈現並交由 MahjongCraft 處理其房間或對局。
     *
     * 必須在控制方塊的方塊實體仍存在時呼叫，同一次移除只呼叫一次：
     *
     * - Minecraft 1.20.1 與 1.21.1：方塊的 `onRemove` 中，呼叫 `super` 之前。
     * - Minecraft 26.1.2：方塊實體的 `preRemoveSideEffects`。這個版本在通知方塊之前就移除方塊實體。
     *   `/setblock` 等指令會略過它，這時由 MahjongCraft 呼叫控制方塊實體的 `preRemoveSideEffects`。
     *   控制方塊實體是容器時不呼叫它，以免掉出物品，只由 MahjongCraft 代為呼叫這個函式。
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
        val tables = requireLookup()(world)
        val stopping = tables?.stoppingWithAuthority == true
        if (tables == null || !(tables.admits(WorldEntryKind.BUSINESS) || stopping)) {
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
            tables.clearReplacedTable(world, table.tableId, table.pos)
        } else {
            tables.onTableReplaced(world, TableControllerRef(table.tableId, table.pos.immutable()))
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
    @JvmSynthetic
    internal fun install(lookup: (ServerLevel) -> MahjongTableWorld?) {
        this.lookup = lookup
    }

    /**
     * 由 MahjongCraft 初始化時提供桌面局況面板的點擊處理。
     *
     * @param click 收到世界、控制方塊位置與點擊的世界座標，回傳是否點在面板上。兩端都會呼叫。
     */
    @JvmSynthetic
    internal fun installStatusPanelClick(click: (Level, BlockPos, Vec3) -> Boolean) {
        statusPanelClick = click
    }

    /** @return 已安裝的查找。MahjongCraft 尚未初始化時拋出例外。 */
    private fun requireLookup(): (ServerLevel) -> MahjongTableWorld? = checkNotNull(lookup) { "MahjongCraft has not initialized its table services yet" }
}
