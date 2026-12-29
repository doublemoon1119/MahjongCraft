package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal

/**
 * 開啟一個畫面的客戶端指令 `/mahjongcraft_client <feature> screen`。
 *
 * @property feature 功能節點名稱。
 * @property open 開啟畫面的動作。
 */
internal abstract class OpenScreenCommand(private val feature: String, private val open: () -> Unit) : ClientCommand {
    /**
     * 註冊這個指令。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>(feature).then(
            literal<S>(SCREEN).executes {
                open()
                1
            },
        ),
    )

    /** 指令節點名稱。 */
    private companion object {
        /** 開啟畫面的子節點。 */
        const val SCREEN: String = "screen"
    }
}
