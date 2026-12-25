package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

/**
 * 決定主題在資源包清單中的位置。清單由下到上排列，上面的資源包優先。
 *
 * - 新啟用的主題放在玩家選取的所有資源包下面。
 * - 更換主題時，新主題放在原本主題的位置，玩家排過的順序因此不變。
 * - 其他資源包的順序不變。
 */
object ThemePackOrder {
    /**
     * 找出實際生效的主題，也就是同類主題中最上面的一個。
     *
     * @param selected 目前選取的資源包，由下到上。
     * @param themes 同一類全部主題的識別碼。
     * @return 主題的識別碼。沒有啟用主題時為 null。
     */
    fun active(selected: List<String>, themes: Set<String>): String? = selected.lastOrNull { it in themes }

    /**
     * 計算換成另一個主題之後的清單。其他同類主題都會關閉。
     *
     * @param selected 目前選取的資源包，由下到上。
     * @param themes 同一類全部主題的識別碼。
     * @param theme 要啟用的主題。null 表示不使用主題。
     * @return 要選取的資源包識別碼，由下到上。
     */
    fun replace(selected: List<SelectedPack>, themes: Set<String>, theme: String?): List<String> {
        val others = selected.filter { it.id !in themes }
        if (theme == null) return others.map(SelectedPack::id)
        val replaced = selected.indexOfLast { it.id in themes }
        val position = if (replaced >= 0) {
            selected.take(replaced).count { it.id !in themes }
        } else {
            others.indexOfFirst(SelectedPack::isPlayerChoice).takeIf { it >= 0 } ?: others.size
        }
        return others.map(SelectedPack::id).toMutableList().apply { add(position, theme) }
    }
}
