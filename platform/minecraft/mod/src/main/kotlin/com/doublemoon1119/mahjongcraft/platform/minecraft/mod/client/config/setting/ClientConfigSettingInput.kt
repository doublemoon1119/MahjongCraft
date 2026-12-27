package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState

/** 一項設定在指令中怎麼輸入。 */
internal sealed interface ClientConfigSettingInput {
    /** 指令中指定這項設定的文字，與語言無關。 */
    val id: String

    /**
     * 依輸入的文字修改設定。
     *
     * @param config 修改前的設定。
     * @param token 輸入的值，不分大小寫。
     * @return 修改後的設定。不接受這個值時為 null。
     */
    fun apply(config: MahjongClientConfigState, token: String): MahjongClientConfigState?

    /**
     * 從幾個選項中選一個，開關也是一種選項。
     *
     * @property options 選項的指令文字與選擇後的修改，依顯示順序排列。
     */
    class Choice(
        override val id: String,
        val options: Map<String, (MahjongClientConfigState) -> MahjongClientConfigState>,
    ) : ClientConfigSettingInput {
        override fun apply(config: MahjongClientConfigState, token: String): MahjongClientConfigState? = options[token.lowercase()]?.invoke(config)
    }

    /**
     * 輸入整數。
     *
     * @property range 可以輸入的範圍。
     * @property read 讀取目前的值。
     * @property update 換成新的值。
     */
    class Number(
        override val id: String,
        val range: IntRange,
        val read: (MahjongClientConfigState) -> Int,
        val update: (MahjongClientConfigState, Int) -> MahjongClientConfigState,
    ) : ClientConfigSettingInput {
        override fun apply(config: MahjongClientConfigState, token: String): MahjongClientConfigState? = token.toIntOrNull()?.takeIf { it in range }?.let { update(config, it) }
    }
}
