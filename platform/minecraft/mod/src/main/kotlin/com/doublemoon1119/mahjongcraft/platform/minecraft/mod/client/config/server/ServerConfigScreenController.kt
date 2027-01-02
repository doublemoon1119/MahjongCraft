package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.showMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 開啟伺服器設定畫面的入口，以及指令 `/mahjongcraft_client server_config screen`。
 *
 * 沒有權限的玩家不能開啟。權限依伺服器送來的指令清單判斷，改變權限時伺服器會重新送出；真正的檢查在伺服器。
 *
 * @property requests 送出要求並配對回覆。
 * @property ruleNames 規則的名稱。
 */
internal class ServerConfigScreenController(
    private val requests: ClientServerConfigRequests,
    private val ruleNames: RuleModuleDisplayNameRegistry,
) : ClientCommand {
    /** 已收到開啟指令，等待下一次客戶端週期處理，避免聊天畫面關閉時一併關掉。 */
    private var pendingOpen = false

    /**
     * 註冊指令。
     *
     * @param events 登記用戶端指令與週期的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
        events.onClientTickEnd {
            if (pendingOpen) {
                pendingOpen = false
                openFromCommand(it)
            }
        }
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>("server_config").then(
            literal<S>("screen").executes {
                pendingOpen = true
                COMMAND_SUCCESS
            },
        ),
    )

    /** 玩家目前是否可以調整所在世界的伺服器設定。 */
    fun isPermitted(): Boolean = Minecraft.getInstance().connection?.commands?.root
        ?.getChild(MinecraftModMetadata.MOD_ID)
        ?.getChild("config") != null

    /**
     * 開啟伺服器設定畫面。
     *
     * @param parent 返回時顯示的畫面。null 表示關回遊戲。
     */
    fun open(parent: Screen?) {
        Minecraft.getInstance().setScreen(ServerConfigScreen(parent = parent, requests = requests, ruleNames = ruleNames))
    }

    /** 有權限時在 [client] 開啟畫面，沒有時只在聊天欄說明。 */
    private fun openFromCommand(client: Minecraft) {
        if (isPermitted()) {
            open(parent = null)
        } else {
            client.player?.showMessage(Component.translatable(MinecraftServerConfigScreenKeys.NO_PERMISSION), false)
        }
    }
}
