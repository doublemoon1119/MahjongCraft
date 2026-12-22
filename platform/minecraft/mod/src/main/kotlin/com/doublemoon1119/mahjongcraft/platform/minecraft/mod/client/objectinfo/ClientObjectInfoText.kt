package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo

import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoLineTextBuilder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.toNameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftObjectInfoKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component

/**
 * 將準星指到的麻將物件資訊組成文字，供資訊提示模組（例如 Jade）顯示。
 *
 * @property ruleNames 規則名稱。
 * @property strategyNames AI 策略名稱。
 * @property tileNames 擴充牌種與外觀樣式的名稱。
 * @param roundInfoLineDisplayRegistry 局況行的翻譯定義。
 * @param tileAssetRegistry 牌種的素材 key。
 * @param tileEmojiRegistry 牌面 emoji。
 */
class ClientObjectInfoText(
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val strategyNames: AiStrategyDisplayNameRegistry,
    private val tileNames: TileDisplayNameRegistry,
    roundInfoLineDisplayRegistry: RoundInfoLineDisplayRegistry,
    tileAssetRegistry: MinecraftTileAssetRegistry,
    tileEmojiRegistry: TileEmojiRegistry,
) {
    /** 局況文字參數診斷記錄器。 */
    private val logger = mahjongCraftLogger(ClientObjectInfoText::class)

    /** 局況行文字，與桌面中央的局況顯示相同。 */
    private val roundLines = RoundInfoLineTextBuilder(
        roundInfoLineDisplayRegistry = roundInfoLineDisplayRegistry,
        tileDisplayNameRegistry = tileNames,
        tileAssetRegistry = tileAssetRegistry,
        tileEmojiRegistry = tileEmojiRegistry,
    ) { message -> logger.warn(message) }

    /**
     * 組成牌桌的資訊，一個元素一行。
     *
     * @param info 公開桌況。
     * @return 規則與人數、狀態，對局中再加上局況行。
     */
    fun table(info: TableObjectInfo): List<Component> = when (info) {
        is TableObjectInfo.Waiting -> listOf(
            summary(ruleModuleId = info.ruleModuleId, playerCount = info.playerCount, maximumPlayerCount = info.maximumPlayerCount),
            Component.translatable(MinecraftRoomScreenKeys.LOBBY_WAITING),
        )

        is TableObjectInfo.Playing -> buildList {
            if (info.ruleModuleId != null && info.playerCount > 0) {
                add(summary(ruleModuleId = info.ruleModuleId, playerCount = info.playerCount, maximumPlayerCount = info.playerCount))
            }
            add(if (info.offlinePaused) offlinePausedLine() else Component.translatable(MinecraftObjectInfoKeys.TABLE_PLAYING))
            info.roundLines.mapTo(this, roundLines::buildLineText)
        }
    }

    /**
     * 組成看得到的牌面名稱。
     *
     * @param face 畫面上看得到的牌面，見 [visibleTileFace]。
     * @return 本地化牌名。
     */
    fun tile(face: TileFaceView): Component = face.toNameText(tileNames)

    /**
     * 組成點棒的點數。
     *
     * @param points 點數。
     * @return 點數文字。
     */
    fun scoringStick(points: Int): Component = Component.translatable(MinecraftObjectInfoKeys.SCORING_STICK_POINTS, points)

    /**
     * 組成 AI 玩家的策略。
     *
     * @param strategyKey 策略 key。
     * @return 策略文字。沒有登記名稱時顯示原始 key。
     */
    fun aiStrategy(strategyKey: String): Component = Component.translatable(
        MinecraftObjectInfoKeys.AI_STRATEGY,
        strategyNames.find(strategyKey)?.let(Component::translatable) ?: Component.literal(strategyKey),
    )

    /** 規則名稱與人數。 */
    private fun summary(ruleModuleId: String, playerCount: Int, maximumPlayerCount: Int): Component = Component.translatable(
        MinecraftRoomScreenKeys.LOBBY_SUMMARY,
        ruleNames.find(ruleModuleId)?.let(Component::translatable) ?: Component.literal(ruleModuleId),
        playerCount,
        maximumPlayerCount,
    )

    /** 真人都離線而暫停，與桌面中央的局況顯示相同。 */
    private fun offlinePausedLine(): Component = Component.translatable(
        MinecraftMessageKeys.ROUND_INFO_OFFLINE_PAUSED,
        Component.translatable(MinecraftMessageKeys.ROUND_INFO_PAUSED).withStyle(ChatFormatting.RED),
    )

    companion object {
        /**
         * 判斷一張牌的牌面能否顯示名稱：只有畫面上看得到正面時可以。蓋著、正在翻面或隱形的牌，即使用戶端知道牌面也不行。
         *
         * @param face 用戶端知道的牌面。不知道時為 `null`。
         * @param pose 牌目前的姿態。翻面動畫開始時就已經是翻完的姿態。
         * @param turning 牌是否正在翻面，畫面上的姿態還沒到 [pose]。
         * @param invisible 牌目前是否隱形，例如等待發牌動畫。
         * @return 可以顯示名稱的牌面，否則為 `null`。
         */
        fun visibleTileFace(face: TileFaceView?, pose: MahjongTilePose, turning: Boolean, invisible: Boolean): TileFaceView? = face?.takeIf {
            !invisible && !turning && pose != MahjongTilePose.FACE_DOWN
        }
    }
}
