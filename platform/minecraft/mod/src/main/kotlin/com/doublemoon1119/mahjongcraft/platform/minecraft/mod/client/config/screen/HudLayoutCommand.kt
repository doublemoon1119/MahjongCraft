package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal

/**
 * 純 client-only 指令 `/mahjongcraft_client hud_layout screen`：直接開啟 HUD 位置編輯器。
 *
 * @property screenController 開啟設定相關畫面的入口。
 */
class HudLayoutCommand(
    private val screenController: MahjongClientConfigScreenController,
) : ClientCommand {
    /**
     * 註冊指令。只能在 client entrypoint 呼叫。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>(HUD_LAYOUT_SUBCOMMAND).then(
            literal<S>(SCREEN_SUBCOMMAND).executes {
                screenController.openFromCommand(ClientConfigCommandTarget.HUD_LAYOUT)
                COMMAND_SUCCESS
            },
        ),
    )

    private companion object {
        /** `hud_layout` 子指令節點。 */
        const val HUD_LAYOUT_SUBCOMMAND: String = "hud_layout"

        /** 開啟畫面的子指令節點。 */
        const val SCREEN_SUBCOMMAND: String = "screen"
    }
}
