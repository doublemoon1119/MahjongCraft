package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.ClientCommandFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.clientSettingUnchangedMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.thenOnOffToggle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_FAILURE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * 純 client-only 指令 `/mahjongcraft_client mouse_mode on|off|toggle`：進入、離開或切換滑鼠模式。
 *
 * - 效果與按鍵相同，只改變目前的狀態，不改「自動進入」等設定。
 * - 不能進入時在聊天欄說明原因。
 *
 * @property controller 滑鼠模式。
 */
class MouseModeCommand(
    private val controller: MouseModeController,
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
        literal<S>(MOUSE_MODE_SUBCOMMAND).thenOnOffToggle(current = controller::isActive, set = ::set),
    )

    /**
     * 進入或離開滑鼠模式。已經是該狀態時只說明沒有改變。
     *
     * @param enabled 是否要在滑鼠模式中。
     * @return Brigadier 結果碼。
     */
    private fun set(enabled: Boolean): Int {
        if (enabled == controller.isActive) {
            ClientCommandFeedback.send(clientSettingUnchangedMessage(settingName = Component.translatable(MinecraftMouseModeKeys.TITLE), enabled = enabled))
            return COMMAND_SUCCESS
        }
        if (!enabled) {
            controller.leave()
            return COMMAND_SUCCESS
        }
        val entry = controller.enter(Minecraft.getInstance())
        entry.messageKey?.let { ClientCommandFeedback.error(Component.translatable(it)) }
        return if (entry == MouseModeEntry.ENTERED) COMMAND_SUCCESS else COMMAND_FAILURE
    }

    private companion object {
        /** `mouse_mode` 子指令節點。 */
        const val MOUSE_MODE_SUBCOMMAND: String = "mouse_mode"
    }
}
