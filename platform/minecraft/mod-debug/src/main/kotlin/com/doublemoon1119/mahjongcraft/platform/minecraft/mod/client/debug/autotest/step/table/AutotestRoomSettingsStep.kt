package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.screenButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.botRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 房主在房間設定頁修改設定，結束時恢復原本的設定。
 *
 * - 套用一項規則設定，再改另一項但不套用，然後換成三人日麻：變更清單列出已套用的那一項會恢復預設值。房間坐滿四人所以不能套用，
 *   離開時的確認畫面列出原因。換回四人日麻時，兩項修改都還在。
 * - 復原後關閉旁觀再開啟：旁觀者手牌可見性恢復原本的選擇，因此沒有尚未套用的變更。
 */
internal object AutotestRoomSettingsStep : AutotestStep {
    override val id: String = "room-settings"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = stepTable.tableId
        if (!context.check("The table is set up", tableId != null) || tableId == null) return
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest prepares a room for its settings"))) return
        val config = checkNotNull(botRoom(tableId)).gameConfig
        try {
            if (!context.openSettings()) return
            if (!context.switchRuleAndBack(tableId)) return
            context.toggleSpectating()
        } finally {
            AutotestCursor.release()
            context.client.setScreen(null)
            withContext(NonCancellable) { context.applyRoomSettings(tableId, config, "The room uses its original settings") }
        }
    }

    /** @return 從牌桌打開設定頁時為 true。 */
    private suspend fun AutotestContext.openSettings(): Boolean {
        val position = stepTable.position
        if (!teleport(x = position.x + 0.5, y = position.y.toDouble(), z = position.z + STANDING_DISTANCE, yaw = -180f, pitch = 30f)) return false
        client.gameMode?.useItemOn(checkNotNull(client.player), InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false))
        if (!check("The room screen opens", waitUntil { client.screen is RoomScreen })) return false
        return check("The settings page opens", pressButton(MinecraftRoomScreenKeys.PAGE_SETTINGS) && waitUntil { button(MinecraftRoomScreenKeys.UNDO) != null })
    }

    /**
     * 關閉一項規則設定並套用，關閉另一項不套用，換成三人日麻再換回來，最後復原。
     *
     * @param tableId 牌桌。
     * @return 每一步都成立時為 true。
     */
    private suspend fun AutotestContext.switchRuleAndBack(tableId: Uuid): Boolean {
        val enabled = count(MinecraftRoomScreenKeys.TRUE)
        if (!check("A rule setting is turned off", pressButton(MinecraftRoomScreenKeys.TRUE) && waitUntil { count(MinecraftRoomScreenKeys.TRUE) == enabled - 1 })) return false
        shootChanges("rule-setting-changed")
        val original = botRoom(tableId)?.gameConfig
        val applied = pressButton(MinecraftRoomScreenKeys.APPLY) && waitUntil { botRoom(tableId)?.gameConfig != original && button(MinecraftRoomScreenKeys.UNDO)?.active == false }
        if (!check("The rule setting is applied", applied)) return false
        if (!check("Another rule setting is turned off", pressButton(MinecraftRoomScreenKeys.TRUE) && waitUntil { count(MinecraftRoomScreenKeys.TRUE) == enabled - 2 })) return false

        if (!chooseRule(RiichiRuleModuleIds.THREE_PLAYER)) return false
        shootChanges("rule-changed")
        checkNotNull(client.screen).onClose()
        if (!check("Leaving with changes asks first", waitForScreen("UnsavedChangesConfirmationScreen"))) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        check("The changes cannot be applied with four players in the room", button(MinecraftClientConfigScreenKeys.APPLY_AND_BACK)?.active == false)
        screenshot("cannot-apply")
        if (!check("Editing continues", pressButton(MinecraftClientConfigScreenKeys.CONTINUE_EDITING) && waitUntil { client.screen is RoomScreen })) return false

        if (!chooseRule(RiichiRuleModuleIds.RIICHI)) return false
        check("Both rule settings are still off after switching back", count(MinecraftRoomScreenKeys.TRUE) == enabled - 2, "${count(MinecraftRoomScreenKeys.TRUE)} of $enabled")
        shootChanges("rule-restored")
        return check("The changes are undone", pressButton(MinecraftRoomScreenKeys.UNDO) && waitUntil { count(MinecraftRoomScreenKeys.TRUE) == enabled - 1 })
    }

    /** 在流程頁籤關閉旁觀再開啟。 */
    private suspend fun AutotestContext.toggleSpectating() {
        val definition = checkNotNull(GlobalContext.get().get<GameConfigPresentationRegistry>().find(RiichiRuleModuleIds.RIICHI))
        val fields = definition.fields.associateBy { it.id }

        /** 單選欄位選項的翻譯鍵。 */
        fun option(fieldId: String, optionId: String): String = checkNotNull((fields.getValue(fieldId).editor as GameConfigEditorSpec.SingleChoice).translationKeyFor(optionId))
        val enabled = option(SPECTATING_FIELD_ID, "mahjongcraft:enabled")
        val disabled = option(SPECTATING_FIELD_ID, "mahjongcraft:disabled")
        val revealed = option(HAND_VISIBILITY_FIELD_ID, "mahjongcraft:revealed")
        val hidden = option(HAND_VISIBILITY_FIELD_ID, "mahjongcraft:hidden")
        val category = definition.categories.first { it.id == fields.getValue(SPECTATING_FIELD_ID).categoryId }.nameTranslationKey

        if (!check("The flow settings open", pressButton(category) && waitUntil { button(enabled) != null })) return
        if (!check("Spectators see the hands", button(revealed) != null)) return
        if (!check("Spectating is turned off", pressButton(enabled))) return
        if (!check("The hands are hidden without spectating", waitUntil { button(hidden) != null })) return
        shootChanges("spectating-off")
        if (!check("Spectating is turned on again", pressButton(disabled))) return
        check("Spectators see the hands again", waitUntil { button(revealed) != null })
        check("No change is left", button(MinecraftRoomScreenKeys.UNDO)?.active == false)
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("spectating-on")
    }

    /**
     * 以鍵盤從規則選單選擇規則。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 設定頁換成這條規則時為 true。
     */
    private suspend fun AutotestContext.chooseRule(ruleModuleId: String): Boolean {
        val koin = GlobalContext.get()
        val names = koin.get<RuleModuleDisplayNameRegistry>()
        val rules = koin.get<GameConfigPresentationRegistry>().ruleModuleIds.toList()
        val selector = screenButtons().firstOrNull { button -> rules.any { rule -> names.find(rule)?.let(button.message::usesKey) == true } }
        if (!check("The rule selector is shown", selector != null)) return false
        selector?.pressNow()
        val screen = checkNotNull(client.screen)
        repeat(rules.size) { screen.pressKey(InputConstants.KEY_UP, 0, 0) }
        repeat(rules.indexOf(ruleModuleId)) { screen.pressKey(InputConstants.KEY_DOWN, 0, 0) }
        screen.pressKey(InputConstants.KEY_RETURN, 0, 0)
        val nameKey = checkNotNull(names.find(ruleModuleId))
        return check("The rule switches to $ruleModuleId", waitUntil { button(nameKey) != null })
    }

    /**
     * 把游標放在復原按鈕上，連同尚未套用的變更清單截圖。
     *
     * @param name 截圖名稱。
     */
    private suspend fun AutotestContext.shootChanges(name: String) {
        val undo = button(MinecraftRoomScreenKeys.UNDO)
        if (!check("The change can be undone: $name", undo?.active == true) || undo == null) return
        AutotestCursor.placeAt(client, undo.x + undo.width / 2, undo.y + undo.height / 2)
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot(name)
        AutotestCursor.release()
    }

    /**
     * 目前畫面中使用 [key] 的第一個按鈕。
     *
     * @param key 翻譯鍵。
     * @return 按鈕。沒有時為 null。
     */
    private fun AutotestContext.button(key: String): AbstractButton? = screenButtons().firstOrNull { it.message.usesKey(key) }

    /**
     * 目前畫面中使用 [key] 的按鈕數量。
     *
     * @param key 翻譯鍵。
     * @return 數量。
     */
    private fun AutotestContext.count(key: String): Int = screenButtons().count { it.message.usesKey(key) }

    /** 允許旁觀的欄位 ID。 */
    private const val SPECTATING_FIELD_ID = "mahjongcraft:spectating_policy"

    /** 旁觀者手牌可見性的欄位 ID。 */
    private const val HAND_VISIBILITY_FIELD_ID = "mahjongcraft:spectator_hand_visibility"

    /** 本機玩家站在牌桌南方多遠。 */
    private const val STANDING_DISTANCE = 3.5

    /** 結束上一個步驟留下的對局時使用的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_room_settings"
}
