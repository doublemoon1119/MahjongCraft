package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

/**
 * 擲骰者相對麻將桌的局部側面。不受桌子在世界中的朝向影響。
 *
 * @property yaw 面向坐在這一側的玩家時的局部朝向角度，以南側為 0 度。世界中的桌子轉角由呈現時另外加上。
 */
enum class MahjongTableSide(val yaw: Float) {
    /** 麻將桌局部北側。 */
    NORTH(yaw = 180.0f),

    /** 麻將桌局部東側。 */
    EAST(yaw = 270.0f),

    /** 麻將桌局部南側。 */
    SOUTH(yaw = 0.0f),

    /** 麻將桌局部西側。 */
    WEST(yaw = 90.0f),
}
