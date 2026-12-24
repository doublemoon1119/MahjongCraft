package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/**
 * 選取資源包並重新載入資源，等到載入畫面消失。載入失敗時遊戲會改掉選取的資源包，不再等原本的載入完成。
 *
 * @param ids 要選取的資源包。
 * @return 載入成功而且選取的資源包都啟用時為 true。
 */
internal suspend fun AutotestContext.selectPacks(ids: List<String>): Boolean {
    client.resourcePackRepository.setSelected(ids)
    val reload = client.reloadResourcePacks()
    val finished = waitUntil {
        client.overlay == null && (reload.isDone || client.resourcePackRepository.selectedIds.toList() != ids)
    } &&
        reload.isDone
    val active = client.resourcePackRepository.selectedIds.toList()
    return check("Resources reload with the selected packs", finished && !reload.isCompletedExceptionally && active == ids, "selected $active")
}
