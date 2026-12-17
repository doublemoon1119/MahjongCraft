package com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/** RoomScreen 可安全解讀的成員外觀來源。 */
sealed interface RoomMemberAppearanceSource {
    /** 使用玩家模型。 */
    data object PlayerModel : RoomMemberAppearanceSource

    /** 優先繪製已載入的本人，缺少時由角色工廠或頭像備援。 */
    data object WorldEntityModel : RoomMemberAppearanceSource

    /** 使用玩家頭像。 */
    data object Portrait : RoomMemberAppearanceSource

    /**
     * 使用註冊的角色預覽。
     *
     * @property actorKey 角色預覽的 Namespaced ID。
     */
    data class ActorPreview(
        val actorKey: String,
    ) : RoomMemberAppearanceSource {
        init {
            NamespacedId.requireValid(actorKey) { "Room actor preview key must be namespaced: $actorKey" }
        }
    }
}
