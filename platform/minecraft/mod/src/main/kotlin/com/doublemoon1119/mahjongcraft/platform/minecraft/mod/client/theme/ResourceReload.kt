package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

/** 一次資源重新載入。 */
fun interface ResourceReload {
    /**
     * 是否已經成功載入。載入失敗時遊戲會改用沒有玩家資源包的清單重新載入，這一次永遠不會完成。
     *
     * @return 成功載入時為 true。
     */
    fun isFinished(): Boolean
}
