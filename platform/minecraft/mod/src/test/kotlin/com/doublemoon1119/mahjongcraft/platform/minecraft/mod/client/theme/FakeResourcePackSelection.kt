package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack
import net.minecraft.network.chat.Component
import net.minecraft.server.packs.resources.ResourceProvider
import java.util.Optional

/**
 * 由測試決定每次載入成敗的資源包清單，失敗時的行為與遊戲相同。
 *
 * @param initial 一開始選取並已存檔的資源包。
 */
internal class FakeResourcePackSelection(initial: List<String>) : ResourcePackSelection {
    /** 目前選取的資源包。 */
    var ids: List<String> = initial

    /** 最後一次存檔的資源包。 */
    var saved: List<String> = initial

    /** 可以使用的主題。 */
    val themeIds = mutableListOf("wood", "bamboo")

    /** 各個資源包提供的外觀檔案。 */
    val files = mutableMapOf<String, Set<String>>()

    /** 列出全部主題的次數。 */
    var listed = 0

    /** 最後一次讀取資源時疊放的資源包。 */
    var stacked: List<String>? = null

    /** 讀取資源時使用的來源。 */
    var resources = ResourceProvider { Optional.empty() }

    /** 每次重新載入選取的資源包。 */
    val reloads = mutableListOf<List<String>>()

    /** 重新尋找資源包時執行。 */
    var onRefresh: () -> Unit = {}

    /** 最後一次重新載入是否成功。 */
    private var finished = false

    override var isReloading: Boolean = false

    override fun selected(): List<SelectedPack> = ids.map { SelectedPack(it, isPlayerChoice = it != "vanilla") }

    override fun themes(): List<ThemePack> {
        listed++
        return themeIds.map(::theme)
    }

    override fun selectedThemes(): List<ThemePack> = themeIds.filter(ids::contains).map(::theme)

    override fun title(id: String): Component = Component.literal(id)

    override fun appearanceFiles(id: String): Set<Identifier> = files[id].orEmpty().map { resourceId("mahjongcraft", it) }.toSet()

    override fun <T> read(ids: List<String>, read: (ResourceProvider) -> T): T {
        stacked = ids
        return read(resources)
    }

    override fun refresh() = onRefresh()

    override fun reload(ids: List<String>): ResourceReload {
        this.ids = ids
        reloads += ids
        finished = false
        isReloading = true
        return ResourceReload { finished }
    }

    override fun save(ids: List<String>) {
        saved = ids
    }

    /** 重新載入成功。 */
    fun finishReload() {
        finished = true
        isReloading = false
    }

    /** 遊戲因載入失敗而關閉玩家的資源包之後執行。 */
    var onCleared: () -> Unit = {}

    /** 重新載入失敗，遊戲關閉玩家的資源包、存檔並再載入一次。 */
    fun failReload() {
        ids = listOf("vanilla")
        saved = ids
        onCleared()
    }

    /** 遊戲自行重新載入完成。 */
    fun finishRecovery() {
        isReloading = false
    }

    /**
     * 以識別碼作為名稱的主題。
     *
     * @param id 資源包的識別碼。
     * @return 主題。
     */
    private fun theme(id: String): ThemePack = ThemePack(id, Component.literal(id))
}
