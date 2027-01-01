package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.network.chat.Component

/**
 * 主題畫面中尚未套用的主題選擇。
 *
 * 目前的主題一律從遊戲的資源包清單讀取，不另外保存。
 *
 * @property switcher 讀取與更換主題。
 */
internal class ThemeDraft(private val switcher: ThemeSwitcher) {
    /** 可以選擇的主題。還沒讀取時為 null。 */
    private var loaded: List<ThemePack>? = null

    /** 目前生效的主題。使用預設外觀時為 null。 */
    var active: ThemePack? = null
        private set

    /** 選擇的主題。選擇預設外觀時為 null。 */
    var chosen: ThemePack? = null
        private set

    /** 會蓋住所選主題的資源包名稱。 */
    var coveredBy: List<Component> = emptyList()
        private set

    /** 所選主題提供的外觀檔案。選擇預設外觀或還沒讀取時為 null。 */
    var changedFiles: Set<Identifier>? = null
        private set

    /** 可以選擇的外觀，第一項是以 null 表示的預設外觀。呼叫 [load] 前只有預設外觀。 */
    val choices: List<ThemePack?>
        get() = listOf(null) + loaded.orEmpty()

    /** 選擇的外觀在 [choices] 中的位置。 */
    val chosenIndex: Int
        get() = choices.indexOfFirst { it?.id == chosen?.id }.coerceAtLeast(0)

    /** 選擇的主題是否與目前的不同。 */
    val isChanged: Boolean
        get() = chosen?.id != active?.id

    /** 是否正在更換主題。 */
    val isSwitching: Boolean
        get() = switcher.isSwitching

    /** 重新讀取目前的主題，保留尚未套用的選擇。可以選擇的主題等下次 [load] 再讀取。 */
    fun read() {
        val keepsChoice = isChanged
        active = switcher.activeTheme()
        if (!keepsChoice) chosen = active
        loaded = null
        coveredBy = emptyList()
        changedFiles = null
    }

    /** 讀取可以選擇的主題。[read] 之後已經讀取過時不重複讀取。選擇的主題已經不存在時改回目前的主題。 */
    fun load() {
        if (loaded != null) return
        val themes = switcher.availableThemes()
        loaded = themes
        if (chosen != null && themes.none { it.id == chosen?.id }) chosen = active
        updateDetails()
    }

    /**
     * 選擇主題，不立即套用。
     *
     * @param theme 主題。null 表示預設外觀。
     */
    fun choose(theme: ThemePack?) {
        chosen = theme
        if (loaded != null) updateDetails()
    }

    /**
     * 選擇清單中前後的外觀，超過頭尾時繞到另一端。
     *
     * @param offset 往後移的數量，負值往前。
     */
    fun step(offset: Int) = choose(choices[Math.floorMod(chosenIndex + offset, choices.size)])

    /** 改回目前的主題。 */
    fun undo() = choose(active)

    /**
     * 套用選擇。完成後重新讀取目前的主題，並捨棄沒有成功套用的選擇。
     *
     * @param onFinished 收到結果，只呼叫一次。
     * @return 接受這次更換時為 true。遊戲正在載入資源時為 false。
     */
    fun apply(onFinished: (ThemeSwitchResult) -> Unit): Boolean = switcher.switchTo(chosen?.id) { result ->
        read()
        undo()
        onFinished(result)
    }

    /** 重新找出所選主題的檔案，以及會蓋住它的資源包。 */
    private fun updateDetails() {
        changedFiles = chosen?.let { switcher.changedFiles(it.id) }
        coveredBy = chosen?.let { switcher.coveringPacks(it.id) }.orEmpty()
    }
}
