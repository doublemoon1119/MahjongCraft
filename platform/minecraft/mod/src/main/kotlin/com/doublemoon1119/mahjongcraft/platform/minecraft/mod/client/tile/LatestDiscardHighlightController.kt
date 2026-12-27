package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import net.minecraft.client.Minecraft

/**
 * 逐 client tick 讓每桌最後打出、仍留在牌河的那張牌外框發光。規則的 [TableTileLayoutProfile.highlightsLatestDiscard]
 * 與玩家的顯示設定都開著才顯示，滑鼠模式中可以鳴牌或胡牌時一律顯示，牌還沒落到牌河或還在移動時不亮。
 */
class LatestDiscardHighlightController(
    private val stateStore: ClientMahjongStateStore,
    private val moduleRegistry: MahjongModuleRegistry,
    private val layoutProfiles: TableTileLayoutProfileRegistry,
    private val configStore: MahjongClientConfigStore,
    private val settlement: ClientDiscardSettlementTracker,
    private val promptStore: ClientDecisionPromptStore,
) {
    /**
     * 註冊 client tick 更新。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onClientTickEnd(::tick)
    }

    /**
     * 依各桌快照的最新捨牌更新所有麻將牌的標示。
     *
     * @param client Minecraft client 狀態與當前世界。
     */
    private fun tick(client: Minecraft) {
        val tiles = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>()?.toList().orEmpty()
        tiles.forEach(MahjongTileEntity::clearLatestDiscardHighlight)
        val enabled = configStore.current.presentationVisibility.latestDiscardHighlightEnabled
        // 滑鼠模式的操作按鈕不說明是誰打出了什麼，可以鳴牌或胡牌時一律標出那張牌。
        val offered = promptStore.prompt?.takeIf { it.triggerPlayerId != null && it.triggerActionId == BuiltInGameActionIds.DISCARD } != null
        if (!enabled && !offered) return
        val latestDiscards = stateStore.gameTableIds().mapNotNull { tableId ->
            val snapshot = stateStore.gameSnapshot(tableId) ?: return@mapNotNull null
            val tileId = snapshot.latestDiscardTileId ?: return@mapNotNull null
            val profile = layoutProfiles.profileFor(moduleRegistry.getModule(snapshot.config).id)
            (tableId to tileId).takeIf { (enabled && profile.highlightsLatestDiscard) || (offered && MouseModeHook.cameraView(tableId) != null) }
        }.toSet()
        if (latestDiscards.isEmpty()) return
        tiles.asSequence()
            .filter { tile -> tile.managedByGame && !tile.animating }
            .filter { tile ->
                val tableId = tile.managedTableId ?: return@filter false
                val matchId = stateStore.matchId(tableId) ?: return@filter false
                val tileId = tile.snapshotTileId(matchId) ?: return@filter false
                (tableId to tileId) in latestDiscards && settlement.isSettled(tableId, matchId, tileId)
            }
            .forEach { tile -> tile.setLatestDiscardHighlight(HIGHLIGHT_COLOR) }
    }

    /** 外框顏色。其他畫面重現最新捨牌標示時共用。 */
    internal companion object {
        /** 最新捨牌的外框色彩：固定不閃爍的珊瑚紅，與準星同種牌提示的青色、金色呼吸光區隔。 */
        const val HIGHLIGHT_COLOR: Int = 0xFF6B4A
    }
}
