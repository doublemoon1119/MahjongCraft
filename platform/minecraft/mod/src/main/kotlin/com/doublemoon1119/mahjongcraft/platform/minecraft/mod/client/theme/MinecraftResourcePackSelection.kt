package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.savedPacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.server.packs.PackResources
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.repository.Pack
import net.minecraft.server.packs.repository.PackRepository
import net.minecraft.server.packs.repository.RepositorySource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import net.minecraft.server.packs.resources.ResourceProvider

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

    override fun selected(): List<SelectedPack> = listedPacks().map { pack ->
        SelectedPack(id = pack.id, isPlayerChoice = pack.isPlayerChoice())
    }

    /** 原版、模組與伺服器要求的資源包無法關閉，即使有標記也不列為主題。 */
    override fun themes(): List<ThemePack> = finder.find(client.resourcePackRepository.availablePacks.filter { it.isPlayerChoice() })

    override fun selectedThemes(): List<ThemePack> = finder.find(listedPacks().filter { it.isPlayerChoice() })

    override fun title(id: String): Component = client.resourcePackRepository.getPack(id)?.title ?: Component.literal(id)

    override fun appearanceFiles(id: String): Set<Identifier> = client.resourcePackRepository.getPack(id)?.open()?.use { resources ->
        buildSet {
            resources.getNamespaces(PackType.CLIENT_RESOURCES).forEach { namespace ->
                APPEARANCE_FOLDERS.forEach { folder ->
                    resources.listResources(PackType.CLIENT_RESOURCES, namespace, folder) { file, _ -> add(file) }
                }
            }
        }
    }.orEmpty()

    /**
     * - 疊放順序交給另一份資源包清單決定，載入器自己的規則（例如 NeoForge 展開子資源包）與實際套用時相同，遊戲的清單不變。
     * - 已選取的資源包沿用遊戲已經打開的內容，結束後不關閉。只有尚未選取的資源包另外打開，讀完就關閉。
     */
    override fun <T> read(ids: List<String>, read: (ResourceProvider) -> T): T {
        val repository = client.resourcePackRepository
        val inUse = OpenedPacks.byId(repository.selectedPacks.map(Pack::getId), client.resourceManager.listPacks().toList())
        val stack = PackRepository(RepositorySource { packs -> repository.availablePacks.forEach(packs::accept) })
        stack.reload()
        stack.setSelected(ids)
        val opened = mutableListOf<PackResources>()
        try {
            val packs = stack.selectedPacks.mapNotNull { pack ->
                inUse[pack.id] ?: pack.takeUnless { it.id in repository.selectedIds }?.open()?.also(opened::add)
            }
            return read(MultiPackResourceManager(PackType.CLIENT_RESOURCES, packs))
        } finally {
            opened.forEach(PackResources::close)
        }
    }

    override fun refresh() = client.resourcePackRepository.reload()

    override fun reload(ids: List<String>): ResourceReload {
        client.resourcePackRepository.setSelected(ids)
        val reload = client.reloadResourcePacks()
        return ResourceReload { reload.isDone && !reload.isCompletedExceptionally }
    }

    /**
     * 寫入的內容與原版的資源包選單相同。原版的寫入方法在清單改變時會立刻再載入一次，所以不使用。
     */
    override fun save(ids: List<String>) {
        val options = client.options
        val packs = client.resourcePackRepository.savedPacks(ids)
        options.resourcePacks.clear()
        options.resourcePacks.addAll(packs.map(Pack::getId))
        options.incompatibleResourcePacks.clear()
        options.incompatibleResourcePacks.addAll(packs.filterNot { it.compatibility.isCompatible }.map(Pack::getId))
        options.save()
    }

    /**
     * 已選取而且列在遊戲清單上的資源包。NeoForge 的子資源包跟著上層一起啟用，不列在清單上，也不寫入遊戲設定。
     *
     * @return 由下到上排列的資源包。
     */
    private fun listedPacks(): List<Pack> = client.resourcePackRepository.let { packs -> packs.selectedPacks.filter { it.id in packs.selectedIds } }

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
