package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.clientSettingUnchangedMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.thenOnOffToggle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_FAILURE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configSaveFailureMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.toggledMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.showMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileLabelRegistry
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * 純 client-only 指令 `/mahjongcraft_client label on|off|toggle`：開啟、關閉或切換牌面角落輔助標籤（給非中文圈玩家看的
 * 數字／字母，見 [TileLabelRegistry]）。
 * 純本機設定，不會送到伺服器（客戶端指令在到達網路層之前就被攔截處理）。
 *
 * 根節點用共用的 [CLIENT_COMMAND_ROOT]，理由見該常數 KDoc。
 *
 * @property configStore 讀取與保存 [MahjongClientConfigState.tileLabelsEnabled] 的本機設定。
 */
class TileLabelCommand(
    private val configStore: MahjongClientConfigStore,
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
        literal<S>(LABEL_SUBCOMMAND).thenOnOffToggle(current = { configStore.current.tileLabelsEnabled }, set = ::set),
    )

    /**
     * 設定開關、立即持久化，並在本地聊天欄回饋「變更前狀態 → 變更後狀態」。已經是該狀態時只說明沒有改變。
     *
     * @param enabled 要設定的狀態。
     * @return Brigadier 結果碼。
     */
    private fun set(enabled: Boolean): Int {
        if (enabled == configStore.current.tileLabelsEnabled) {
            Minecraft.getInstance().player?.showMessage(
                message = clientSettingUnchangedMessage(settingName = Component.translatable(MinecraftClientConfigScreenKeys.TILE_LABELS), enabled = enabled),
                aboveHotbar = false,
            )
            return COMMAND_SUCCESS
        }
        return when (val result = configStore.setTileLabelsEnabled(enabled)) {
            is MahjongClientConfigUpdateResult.Success -> {
                Minecraft.getInstance().player?.showMessage(tileLabelsToggledMessage(enabled), false)
                COMMAND_SUCCESS
            }

            is MahjongClientConfigUpdateResult.Failure -> {
                Minecraft.getInstance().player?.showMessage(
                    message = configSaveFailureMessage(
                        settingName = Component.translatable(MinecraftClientConfigScreenKeys.TILE_LABELS),
                        details = result.message,
                    ),
                    aboveHotbar = false,
                )
                COMMAND_FAILURE
            }
        }
    }

    /**
     * 組合切換訊息：前綴 + 切換前狀態 → 切換後狀態。
     *
     * @param enabled 切換後是否為開啟狀態。
     */
    private fun tileLabelsToggledMessage(enabled: Boolean): MutableComponent = toggledMessage(
        prefixKey = MinecraftMessageKeys.TILE_LABELS_TOGGLE_PREFIX,
        enabled = enabled,
        onKey = MinecraftMessageKeys.TILE_LABELS_STATE_ON,
        offKey = MinecraftMessageKeys.TILE_LABELS_STATE_OFF,
    )

    private companion object {
        /** `label` 子指令節點。 */
        const val LABEL_SUBCOMMAND: String = "label"
    }
}
