package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.repository.Pack

/**
 * 以遊戲用戶端實作 [ResourcePackSelection]。
 *
 * @property finder 尋找主題資源包。
 */
class MinecraftResourcePackSelection(private val finder: ThemePackFinder) : ResourcePackSelection {
    /** 遊戲用戶端。 */
    private val client: Minecraft
        get() = Minecraft.getInstance()

    override val isReloading: Boolean
        get() = client.overlay != null

    override fun selected(): List<SelectedPack> = client.resourcePackRepository.selectedPacks.map { pack ->
        SelectedPack(id = pack.id, isPlayerChoice = pack.isPlayerChoice())
    }

    /** 原版、模組與伺服器要求的資源包無法關閉，即使有標記也不列為主題。 */
    override fun themes(): List<ThemePack> = finder.find(client.resourcePackRepository.availablePacks.filter { it.isPlayerChoice() })

    override fun selectedThemes(): List<ThemePack> = finder.find(client.resourcePackRepository.selectedPacks.filter { it.isPlayerChoice() })

    override fun title(id: String): Component = client.resourcePackRepository.getPack(id)?.title ?: Component.literal(id)

    override fun appearanceFiles(id: String): Set<String> = client.resourcePackRepository.getPack(id)?.open()?.use { resources ->
        buildSet {
            APPEARANCE_FOLDERS.forEach { folder ->
                resources.listResources(PackType.CLIENT_RESOURCES, "mahjongcraft", folder) { file, _ -> add(file.path) }
            }
        }
    }.orEmpty()

    override fun refresh() = client.resourcePackRepository.reload()

    override fun reload(ids: List<String>): ResourceReload {
        client.resourcePackRepository.setSelected(ids)
        val reload = client.reloadResourcePacks()
        return ResourceReload { reload.isDone && !reload.isCompletedExceptionally }
    }

    /**
     * 寫入的內容與原版的資源包選單相同。原版的寫入方法在清單改變時會立刻再載入一次，所以不使用。
     */
    override fun save() {
        val options = client.options
        val packs = client.resourcePackRepository.selectedPacks.filterNot(Pack::isFixedPosition)
        options.resourcePacks.clear()
        options.resourcePacks.addAll(packs.map(Pack::getId))
        options.incompatibleResourcePacks.clear()
        options.incompatibleResourcePacks.addAll(packs.filterNot { it.compatibility.isCompatible }.map(Pack::getId))
        options.save()
    }

    /**
     * 資源包是否由玩家決定開關與位置。
     *
     * @return 可以關閉而且位置不固定時為 true。
     */
    private fun Pack.isPlayerChoice(): Boolean = !isRequired && !isFixedPosition

    private companion object {
        /** 決定外觀的資料夾。 */
        val APPEARANCE_FOLDERS = listOf("textures", "models", "blockstates")
    }
}
