package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySoundCategory
import net.minecraft.network.chat.Component

/**
 * 牌譜回放的音效子頁，每種聲音一列，可以開啟或關閉。
 *
 * @param session 此畫面所屬的共用瀏覽 session。
 * @param replay 開啟此畫面的回放畫面，完成後回到它。
 */
internal class HistoryReplaySoundScreen(
    session: HistoryBrowseSession,
    replay: HistoryReplayScreen,
) : HistoryReplaySettingsScreen(
    title = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SOUNDS),
    session = session,
    replay = replay,
) {
    override val rows: List<HistoryReplaySettingRow> = HistoryReplaySoundCategory.entries.map { category ->
        HistoryReplaySettingRow.Choice(
            label = Component.translatable(category.nameKey),
            description = Component.translatable(category.descriptionKey),
            options = listOf(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_ON), Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_OFF)),
            current = { if (session.replaySounds.isOn(category)) ON_INDEX else OFF_INDEX },
            select = { session.replaySounds.set(category, on = it == ON_INDEX) },
        )
    }

    override val isDefault: Boolean get() = session.replaySounds.isDefault

    override fun reset() {
        session.replaySounds.reset()
    }

    /** 選項的位置。 */
    private companion object {
        /** 開啟。 */
        const val ON_INDEX = 0

        /** 關閉。 */
        const val OFF_INDEX = 1
    }
}
