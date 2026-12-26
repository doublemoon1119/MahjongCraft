package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.TableStatusInteraction
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 右鍵切換桌面局況面板的頁面，並在顯示文字時隱藏桌子中央的牌與物件。
 *
 * - 點面板或桌子中央的牌與物件都會切換。每位玩家各自切換，不影響別人。
 * - 玩家關閉面板時不切換，中央的牌與物件一直顯示。
 *
 * @property panel 提供面板的顯示設定。
 */
class TableStatusPageController(private val panel: TableStatusPanelRenderer) {
    /**
     * 登記事件。要在其他處理點擊實體的元件之前登記。
     *
     * @param events 用戶端事件。
     */
    fun register(events: ClientEvents) {
        TableStatusInteraction.onClientClick = ::turnPage
        events.onClientUseEntity { _, level, _, entity -> useEntity(level, entity) }
        events.onClientTickEnd { client -> refreshHidden(client.level) }
        events.onClientDisconnect { HiddenTableCenterEntities.replace(emptySet()) }
    }

    /**
     * 以游標點擊牌桌時，點到桌子中央的牌、物件或面板就翻頁。
     *
     * @param level 用戶端世界。
     * @param entity 點到的實體。沒有點到時為 null。
     * @param tabletop 點到的桌面位置。沒有點到桌面時為 null。
     * @param controllerPos 桌子的控制方塊位置。
     * @return 已翻頁時為 true。
     */
    internal fun click(level: ClientLevel, entity: Entity?, tabletop: Vec3?, controllerPos: BlockPos): Boolean = if (entity != null) {
        useEntity(level, entity) != InteractionResult.PASS
    } else {
        panel.isEnabled && tabletop != null && TableStatusInteraction.click(level, controllerPos, tabletop)
    }

    /**
     * 翻到下一頁。
     *
     * @param status 被點到的面板。
     */
    private fun turnPage(status: MahjongTableStatusEntity) {
        if (!panel.isEnabled) return
        status.page++
        refreshHidden(status.level() as? ClientLevel)
    }

    /**
     * 點到桌子中央的牌或物件時翻頁。
     *
     * @param level 用戶端世界。
     * @param entity 被點到的實體。
     * @return 屬於桌子中央時結束這次操作，不通知伺服器。否則交給其他處理。
     */
    private fun useEntity(level: ClientLevel, entity: Entity): InteractionResult {
        if (!panel.isEnabled) return InteractionResult.PASS
        val id = entity.uuid.toKotlinUuid()
        val status = panels(level).firstOrNull { id in it.centerEntityIds } ?: return InteractionResult.PASS
        turnPage(status)
        // 回傳成功時會把這次點擊送到伺服器，第三方物件可能因此有反應。
        return InteractionResult.FAIL
    }

    /**
     * 重新決定要隱藏哪些中央物件。
     *
     * @param level 用戶端世界。沒有時全部恢復顯示。
     */
    private fun refreshHidden(level: ClientLevel?) {
        val hidden = mutableSetOf<Uuid>()
        if (level != null && panel.isEnabled) {
            panels(level).forEach { status ->
                val ids = status.centerEntityIds
                if (ids.isNotEmpty() && TableStatusPages.of(status.lines, hasObjects = true).pageAt(status.page) != TableStatusPages.Page.Objects) hidden += ids
            }
        }
        HiddenTableCenterEntities.replace(hidden)
    }

    /** [level] 中已載入的面板。 */
    private fun panels(level: ClientLevel): List<MahjongTableStatusEntity> = level.entitiesForRendering().filterIsInstance<MahjongTableStatusEntity>()
}
