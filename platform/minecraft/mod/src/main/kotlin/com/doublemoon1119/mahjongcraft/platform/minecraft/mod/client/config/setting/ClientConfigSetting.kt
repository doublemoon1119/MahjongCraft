package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import net.minecraft.network.chat.Component

/**
 * 一項可以列出的用戶端設定。
 *
 * @property section 所屬的分類。
 * @property nameKey 名稱的翻譯鍵。
 * @property input 在指令中怎麼輸入。只能在畫面上拖動的 HUD 位置為 null。
 * @property text 目前的值的文字。
 */
internal class ClientConfigSetting(
    val section: ClientConfigSection,
    val nameKey: String,
    val input: ClientConfigSettingInput?,
    val text: (MahjongClientConfigState) -> Component,
) {
    /** 本地化的名稱。 */
    val name: Component get() = Component.translatable(nameKey)
}
