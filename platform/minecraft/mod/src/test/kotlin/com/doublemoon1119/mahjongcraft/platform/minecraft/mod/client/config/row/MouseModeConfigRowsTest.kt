package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證設定畫面與滑鼠模式設定面板共用的選項。 */
class MouseModeConfigRowsTest {
    /** 改變一列時只改對應的設定，其他設定不變。 */
    @Test
    fun `each row changes only its own setting`() {
        assertEquals(CONFIG.copy(autoEnterEnabled = true), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_AUTO_ENTER) { it.toggle() })
        assertEquals(CONFIG.copy(zoomPercent = 105), changed<ConfigRow.Number>(MinecraftClientConfigScreenKeys.MOUSE_MODE_ZOOM) { it.change(105) })
        assertEquals(CONFIG.copy(pitchDegrees = 50), changed<ConfigRow.Number>(MinecraftClientConfigScreenKeys.MOUSE_MODE_PITCH) { it.change(50) })
        assertEquals(CONFIG.copy(wallEnabled = false), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_WALL) { it.toggle() })
        assertEquals(CONFIG.copy(laidHandsEnabled = true), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_LAID_HANDS) { it.toggle() })
        assertEquals(CONFIG.copy(waitsEnabled = false), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_WAITS) { it.toggle() })
        assertEquals(CONFIG.copy(dealInTilesEnabled = false), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_DEAL_IN_TILES) { it.toggle() })
        assertEquals(CONFIG.copy(tileProjectionEnabled = false), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_TILE_PROJECTION) { it.toggle() })
        assertEquals(CONFIG.copy(handAnalysisEnabled = false), changed<ConfigRow.Toggle>(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_ANALYSIS) { it.toggle() })
        assertEquals(
            expected = CONFIG.copy(discardStyle = MouseModeDiscardStyle.SINGLE_CLICK),
            actual = changed<ConfigRow.Choice>(MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE) { it.select(MouseModeDiscardStyle.SINGLE_CLICK.ordinal) },
        )
        assertEquals(
            expected = CONFIG.copy(quickDiscardDrawn = MouseModeQuickInput.DOUBLE_CLICK_BLANK),
            actual = changed<ConfigRow.Choice>(MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_DISCARD) { it.select(MouseModeQuickInput.DOUBLE_CLICK_BLANK.ordinal) },
        )
    }

    /** 遊玩與旁觀各自只列出用得到的段落，兩邊合起來沒有漏掉任何一個。 */
    @Test
    fun `playing and spectating list only the sections they use`() {
        val playing = MouseModeConfigSection.entries.filter { it.appliesTo(spectating = false) }
        val spectating = MouseModeConfigSection.entries.filter { it.appliesTo(spectating = true) }

        assertEquals(listOf(MouseModeConfigSection.CAMERA, MouseModeConfigSection.TABLE, MouseModeConfigSection.PLAYING), playing)
        assertEquals(listOf(MouseModeConfigSection.CAMERA, MouseModeConfigSection.TABLE, MouseModeConfigSection.SPECTATING), spectating)
        assertEquals(MouseModeConfigSection.entries, MouseModeConfigRows.sections(CONFIG) {}.keys.toList())
    }

    /** 選項列顯示目前的選項。 */
    @Test
    fun `choices show the current setting`() {
        val row = rowOf(MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE) {} as ConfigRow.Choice

        assertEquals(MouseModeDiscardStyle.entries.size, row.labels.size)
        assertEquals(MouseModeDiscardStyle.DOUBLE_CLICK.ordinal, row.selected)
    }

    /**
     * 操作一列後得到的設定。
     *
     * @param T 這一列的種類。
     * @param nameKey 這一列名稱的翻譯鍵。
     * @param operate 對這一列做的操作。
     * @return 改好的設定。沒有改變時為 null。
     */
    private inline fun <reified T : ConfigRow> changed(nameKey: String, operate: (T) -> Unit): MouseModeConfig? {
        var result: MouseModeConfig? = null
        operate(rowOf(nameKey) { result = it } as T)
        return result
    }

    /** 名稱使用這個翻譯鍵的列。 */
    private fun rowOf(nameKey: String, change: (MouseModeConfig) -> Unit): ConfigRow = MouseModeConfigRows.sections(CONFIG, change = change).values.flatten().single { (it.name.contents as TranslatableContents).key == nameKey }

    private companion object {
        /** 與預設不同的設定，確認其他欄位保留下來。 */
        val CONFIG: MouseModeConfig = MouseModeConfig(discardStyle = MouseModeDiscardStyle.DOUBLE_CLICK, quickPass = MouseModeQuickInput.RIGHT_CLICK, keyHintEnabled = false)
    }
}
