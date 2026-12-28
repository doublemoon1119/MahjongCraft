package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.ClientConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerProfileResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.ClientRoomInvitationStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.ClientTableSpaceObstructionStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.PauseAwareClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification.PlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomMemberAppearanceSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableLayoutFitChecker
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import kotlin.uuid.toKotlinUuid

/**
 * 純 client-only 指令 `/mahjongcraft_client room_config screen`：開啟玩家目前所在房間的 [RoomScreen] 設定頁。
 *
 * - 由 [PlayerFeedbackPublisher] 印出的「所在麻將遊戲的規則」訊息點擊觸發，玩家也可以自己手動輸入。
 *   用戶端指令在到達網路層之前就被攔截處理，不會送到伺服器。
 * - 只開啟玩家自己實際身處（[ClientMahjongStateStore.findTableWhereSeated]）的那間房間，不接受指定其他桌子。
 * - 一般成員開啟唯讀設定，只有房主能編輯。伺服器端 `UpdateConfigUseCase` 的房主驗證仍是唯一權威判斷。
 *
 * 指令本身只設定 [pendingOpen]，[openScreen] 延後到下一次用戶端 tick 結束才執行：
 *
 * - 在聊天室輸入指令按下 Enter 時，原版 `ChatScreen.keyPressed()` 在指令執行之後、同一次呼叫內再呼叫一次
 *   `client.setScreen(null)` 關閉聊天視窗。若 `setScreen(RoomScreen)` 在同一次呼叫中同步執行，會立刻被蓋掉。
 * - `Minecraft` 是 `ReentrantBlockableEventLoop`。`execute { ... }` 只在呼叫端不在 client 執行緒、或正在跑佇列任務時才排入佇列。
 *   從指令 callback 呼叫會原地同步執行，不會延後，因此改用 tick 事件，排在 `keyPressed()` 整個呼叫鏈結束之後。
 * - 點擊聊天訊息裡的連結不會觸發 `ChatScreen` 的這段收尾邏輯。
 *
 * 根節點用共用的 [CLIENT_COMMAND_ROOT]，理由見該常數 KDoc。
 *
 * @property stateStore 查詢本地玩家座位與房間快照。
 * @property characters 此連線已授權的角色描述。
 * @property configPresentations 已登記的設定欄位與規則呈現定義。
 * @property configResolver 將遊戲設定解析為欄位值。
 * @property ruleNames 規則模組顯示名稱登錄表。
 * @property portraitRenderer 成員頭像繪製器。
 * @property aiStrategies 可選 AI 策略登錄表。
 * @property aiStrategyNames AI 策略顯示名稱登錄表。
 * @property appearanceSources 成員外觀來源登錄表。
 * @property indicatorTextResolver 規則公開指標的文字解析器。
 * @property indicatorIconResolver 規則公開指標的圖示與牌面範圍解析器。
 * @property tileFaces 畫公開指標牌面範圍的牌面繪製器。
 * @property json 編碼設定更新使用的 JSON 格式。
 * @property networkRegistries 設定與網路 DTO 轉換所需的登錄表。
 * @property profileResolver 玩家名稱與外觀資料解析器。
 * @property displayNames 共用的成員名稱解析器。
 * @property clock 共用的客戶端回覆等待時鐘。
 * @property ruleCatalogue 從房間設定開啟規則一覽的控制器。
 * @property tableSpaceObstructions 等待開局桌子被擋住的擺牌格。
 * @property tableLayoutFit 依房間選項排出的牌桌放不放得下所有的牌。
 * @property invitations 伺服器回覆的、目前不能邀請的玩家。
 */
class RoomConfigScreenCommand(
    private val stateStore: ClientMahjongStateStore,
    private val characters: AiCharacterClientStateStore,
    private val configPresentations: GameConfigPresentationRegistry,
    private val configResolver: GameConfigPresentationResolver,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val portraitRenderer: PlayerPortraitRenderer,
    private val aiStrategies: MahjongAiStrategyRegistry,
    private val aiStrategyNames: AiStrategyDisplayNameRegistry,
    private val appearanceSources: RoomMemberAppearanceSourceRegistry,
    private val indicatorTextResolver: PublicPlayerIndicatorTextResolver,
    private val indicatorIconResolver: PublicPlayerIndicatorIconResolver,
    private val tileFaces: MahjongTileFaceRenderer,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
    private val profileResolver: ClientPlayerProfileResolver,
    private val displayNames: ClientPlayerDisplayNameResolver,
    private val clock: PauseAwareClientMonotonicClock,
    private val ruleCatalogue: RuleCatalogueScreenController,
    private val tableSpaceObstructions: ClientTableSpaceObstructionStore,
    private val tableLayoutFit: TableLayoutFitChecker,
    private val invitations: ClientRoomInvitationStore,
) : ClientCommand {
    /** 已收到開啟指令，等待下一次客戶端週期處理。 */
    private var pendingOpen = false

    /**
     * 註冊指令。只能在 client entrypoint 呼叫。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
        events.onClientTickEnd {
            if (pendingOpen) {
                pendingOpen = false
                openScreen()
            }
        }
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>(ROOM_CONFIG_SUBCOMMAND).then(
            literal<S>(SCREEN_SUBCOMMAND).executes {
                pendingOpen = true
                COMMAND_SUCCESS
            },
        ),
    )

    /** 資格檢查通過才開畫面，否則在本地顯示原因（純本機顯示，不送到伺服器）。 */
    private fun openScreen() {
        val client = Minecraft.getInstance()
        val localPlayerId = client.player?.uuid?.toKotlinUuid()
        val tableId = localPlayerId?.let(stateStore::findTableWhereSeated)
        val snapshot = tableId?.let(stateStore::roomSnapshot)
        if (tableId == null || snapshot == null || !snapshot.isInRoom) {
            client.gui.setOverlayMessage(Component.translatable(MinecraftMessageKeys.PLAYER_NOT_IN_ANY_GAME), false)
            return
        }
        client.setScreen(
            RoomScreen(
                stateStore = stateStore,
                characters = characters,
                displayNames = displayNames,
                clock = clock,
                tableId = tableId,
                configPresentations = configPresentations,
                configResolver = configResolver,
                ruleNames = ruleNames,
                portraitRenderer = portraitRenderer,
                aiStrategies = aiStrategies,
                aiStrategyNames = aiStrategyNames,
                appearanceSources = appearanceSources,
                indicatorTextResolver = indicatorTextResolver,
                indicatorIconResolver = indicatorIconResolver,
                tileFaces = tileFaces,
                json = json,
                networkRegistries = networkRegistries,
                profileResolver = profileResolver,
                ruleCatalogue = ruleCatalogue,
                tableSpaceObstructions = tableSpaceObstructions,
                tableLayoutFit = tableLayoutFit,
                invitations = invitations,
                openSettings = true,
            ),
        )
    }

    private companion object {
        /** `room_config` 子指令節點。 */
        const val ROOM_CONFIG_SUBCOMMAND: String = "room_config"

        /** 開啟畫面的子指令，跟 [ClientConfigCommand] 的 `screen` 子節點用途一致。 */
        const val SCREEN_SUBCOMMAND: String = "screen"
    }
}
