package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.guiCursorX
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.guiCursorY
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftHudKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.DiscardSource
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.phys.EntityHitResult
import kotlin.uuid.toKotlinUuid

/**
 * 準星指著牌河裡的牌，或副露中鳴來的那張牌時，在準星下方顯示是誰打出的。以游標操作牌桌時改為跟著游標。
 *
 * @property stateStore 玩家看得到的桌況。
 * @property configStore 客戶端顯示設定。
 * @property playerNames 真人與 AI 的顯示名稱。
 * @property settlement 捨牌是否已經落到牌河。
 */
class DiscardSourceHudRenderer(
    private val stateStore: ClientMahjongStateStore,
    private val configStore: MahjongClientConfigStore,
    private val playerNames: ClientPlayerDisplayNameResolver,
    private val settlement: ClientDiscardSettlementTracker,
) {
    /**
     * 呼叫端只在沒有開啟畫面或以游標操作牌桌、也沒有隱藏 HUD 時呼叫。牌還沒落到牌河或還在移動時不顯示。
     *
     * @param context 本幀繪製環境。
     */
    fun render(context: GuiCanvas) {
        if (!configStore.current.presentationVisibility.discardSourceEnabled) return
        val client = Minecraft.getInstance()
        val tile = (client.hitResult as? EntityHitResult)?.entity as? MahjongTileEntity ?: return
        if (!tile.managedByGame || tile.animating) return
        val tableId = tile.managedTableId ?: return
        val matchId = stateStore.matchId(tableId) ?: return
        val tileId = tile.snapshotTileId(matchId) ?: return
        if (!settlement.isSettled(tableId, matchId, tileId)) return
        val snapshot = stateStore.gameSnapshot(tableId) ?: return
        val source = DiscardSource.of(snapshot, tileId, client.player?.uuid?.toKotlinUuid()) ?: return
        val text = discardSourceText(source.relation) { playerNames.resolve(tableId, source.discarderId.toString()) }
        val renderer = client.font
        val followsCursor = client.screen is TableOperationScreen
        val centerX = if (followsCursor) client.guiCursorX.toInt() else context.guiWidth() / 2
        val centerY = if (followsCursor) client.guiCursorY.toInt() else context.guiHeight() / 2
        val gap = if (followsCursor) CURSOR_GAP else CROSSHAIR_GAP
        val width = renderer.width(text)
        val x = (centerX - width / 2).coerceIn(0, (context.guiWidth() - width).coerceAtLeast(0))
        val y = (centerY + gap).coerceAtMost(context.guiHeight() - renderer.lineHeight)
        context.drawString(renderer, text, x, y, TEXT_COLOR)
    }

    private companion object {
        /** 文字頂端與畫面中心（準星）的距離。 */
        const val CROSSHAIR_GAP: Int = 10

        /** 跟著游標時，文字頂端與游標尖端的距離，避開游標本身。 */
        const val CURSOR_GAP: Int = 18

        /** 文字色彩。 */
        const val TEXT_COLOR: Int = 0xFFFFFF
    }
}

/**
 * 打出者的說明文字：自己打的牌只說是自己。入座時加上打出者相對自己的位置。旁觀時只有名字。
 *
 * @param relation 打出者相對觀看者的位置。觀看者沒有入座時為 null。
 * @param discarderName 打出者的顯示名稱。自己打的牌不會取用。
 * @return 可直接顯示的文字。
 */
internal fun discardSourceText(relation: RelativeDirection?, discarderName: () -> String): Component = when (relation) {
    RelativeDirection.Self -> Component.translatable(MinecraftHudKeys.DISCARD_SOURCE_SELF)
    null -> Component.translatable(MinecraftHudKeys.DISCARD_SOURCE, discarderName())
    else -> Component.translatable(MinecraftHudKeys.DISCARD_SOURCE_SEATED, Component.translatable(relationKey(relation)), discarderName())
}

/**
 * 相對位置的翻譯鍵。
 *
 * @param relation 上家、對家或下家。
 * @return 對應的翻譯鍵。
 */
private fun relationKey(relation: RelativeDirection): String = when (relation) {
    RelativeDirection.Left -> MinecraftHudKeys.RELATION_LEFT
    RelativeDirection.Across -> MinecraftHudKeys.RELATION_ACROSS
    RelativeDirection.Right -> MinecraftHudKeys.RELATION_RIGHT
    RelativeDirection.Self -> error("A player's own discard has no relation text")
}
