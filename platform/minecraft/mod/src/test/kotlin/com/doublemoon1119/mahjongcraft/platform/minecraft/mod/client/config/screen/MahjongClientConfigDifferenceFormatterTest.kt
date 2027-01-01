package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.automatic.AutomaticControlDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlDisplayResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.ClientAutomaticControlDraftState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeHandTilt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 設定頁底部與未保存變更確認畫面共用的差異文字。 */
class MahjongClientConfigDifferenceFormatterTest {
    /** 呈現可見性變更時列出自動操作狀態 HUD。 */
    @Test
    fun `visibility changes include automatic control status`() {
        val from = MahjongClientConfigState()
        val to = from.copy(
            presentationVisibility = from.presentationVisibility.copy(automaticControlStatusEnabled = false),
        )

        val summary = clientConfigDifferenceText(from, to)

        val changeNames = summary.siblings.mapNotNull { sibling ->
            val change = sibling.contents as? TranslatableContents ?: return@mapNotNull null
            (change.args.firstOrNull() as? Component)?.contents as? TranslatableContents
        }

        assertTrue(changeNames.any { it.key == "mahjongcraft.client_config.presentation.automatic_control_status" })
    }

    /** HUD 只移動一點點時，前後的百分比仍然不同；整數的百分比不帶小數。 */
    @Test
    fun `small hud layout changes show different percentages`() {
        val from = MahjongClientConfigState(hudLayout = MahjongHudLayoutConfig(decisionPanelY = 0.5))
        val to = MahjongClientConfigState(hudLayout = MahjongHudLayoutConfig(decisionPanelY = 0.5025))

        val change = clientConfigDifferenceText(from, to).siblings.mapNotNull { it.contents as? TranslatableContents }
            .single { it.key == "mahjongcraft.hud_layout.change.y" }

        assertEquals(listOf<Any>("50", "50.25"), change.args.drop(1))
    }

    /** HUD 位置異動時顯示自動操作狀態的位置差異。 */
    @Test
    fun `hud layout changes include the automatic control status position`() {
        val from = MahjongClientConfigState()
        val to = from.copy(
            hudLayout = from.hudLayout.copy(
                automaticControlStatusX = from.hudLayout.automaticControlStatusX + 0.1,
                automaticControlStatusY = from.hudLayout.automaticControlStatusY + 0.1,
            ),
        )

        val summary = clientConfigDifferenceText(from, to)

        val change = summary.siblings
            .mapNotNull { it.contents as? TranslatableContents }
            .single { it.key == "mahjongcraft.hud_layout.change.xy" }
        val name = assertIs<TranslatableContents>(assertIs<Component>(change.args[0]).contents)

        assertEquals("mahjongcraft.hud_layout.automatic_control_status", name.key)
    }

    /** 滑鼠模式的每一項設定改變時都列出來。不列在畫面上的按鍵提示與離開過的場次不算。 */
    @Test
    fun `mouse mode changes list every setting on the screen`() {
        val from = MahjongClientConfigState()
        val to = from.copy(
            mouseMode = MouseModeConfig(
                autoEnterEnabled = true,
                zoomPercent = 120,
                pitchDegrees = 50,
                handTilt = MouseModeHandTilt.UPRIGHT,
                discardStyle = MouseModeDiscardStyle.DOUBLE_CLICK,
                quickPass = MouseModeQuickInput.RIGHT_CLICK,
                quickDiscardDrawn = MouseModeQuickInput.DOUBLE_CLICK_BLANK,
                wallEnabled = false,
                laidHandsEnabled = true,
                waitsEnabled = false,
                dealInTilesEnabled = false,
                tileProjectionEnabled = false,
                handAnalysisEnabled = false,
                keyHintEnabled = false,
            ),
        )

        val names = clientConfigDifferenceText(from, to).siblings.mapNotNull { sibling ->
            val change = sibling.contents as? TranslatableContents ?: return@mapNotNull null
            ((change.args.firstOrNull() as? Component)?.contents as? TranslatableContents)?.key?.substringAfterLast('.')
        }

        assertEquals(listOf("auto_enter", "zoom", "pitch", "hand_tilt", "discard_style", "quick_pass", "quick_discard", "wall", "laid_hands", "waits", "deal_in_tiles", "tile_projection", "hand_analysis"), names)
    }

    /** 遠端本局草稿差異能顯示已登記名稱與未知 ID 回退名稱。 */
    @Test
    fun `remote-only changes include registered and unknown control names`() {
        val registry = AutomaticControlDisplayRegistryImpl().apply {
            register(AutomaticControlDisplayDefinition("example:auto", AutomaticControlDisplay("example.auto", "example.auto.description", 1)))
            freeze()
        }
        val baseline = PlayerAutomaticControlSnapshot(
            gameId = Uuid.random(),
            matchId = Uuid.random(),
            ruleModuleId = "mahjongcraft:riichi",
            revision = 1,
            supportedControlIds = setOf("example:auto", "example:unknown"),
            enabledControlIds = setOf("example:auto"),
        )
        val remote = ClientAutomaticControlDraftState(
            baseline = baseline,
            enabledControlIds = setOf("example:unknown"),
            forcedControlIds = emptySet(),
            pendingRequestId = null,
            stale = false,
            failure = null,
            unavailable = false,
        )
        val config = MahjongClientConfigState()

        val summary = clientConfigDifferenceText(config, config, remote, AutomaticControlDisplayResolver(registry))
        val changes = summary.siblings.mapNotNull { it.contents as? TranslatableContents }
        val names = changes.map { assertIs<Component>(it.args[0]) }

        assertEquals(2, changes.size)
        assertEquals("example.auto", assertIs<TranslatableContents>(names[0].contents).key)
        assertTrue(names[1].string.contains("example:unknown"))
        assertEquals("mahjongcraft.client_config.enabled", assertIs<TranslatableContents>(assertIs<Component>(changes[0].args[1]).contents).key)
        assertEquals("mahjongcraft.client_config.disabled", assertIs<TranslatableContents>(assertIs<Component>(changes[0].args[2]).contents).key)
    }
}
