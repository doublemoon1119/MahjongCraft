package com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0

/** 只解析宣告式的頭像來源，不生成或控制世界中的角色。世界角色由各 Minecraft 版本的 `NativeMahjongExtension` 登記。 */
fun interface PlayerPortraitSourceProvider {
    /**
     * 解析指定玩家的 portrait 來源。
     *
     * @param context 規則中立的玩家身分。
     * @return 可用的 portrait 來源。沒有來源時為 null。
     */
    fun resolve(context: PlayerPortraitSourceContext): PlayerPortraitSource?
}
