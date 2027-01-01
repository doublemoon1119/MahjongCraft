package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.handbook.MinecraftHandbookScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ServerConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModBlocks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.ChatFormatting
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.lwjgl.glfw.GLFW

/**
 * 開啟麻將手冊快捷畫面：按鍵（預設分號）、拿著麻將手冊按右鍵與指令三種入口。
 *
 * 從快捷畫面開啟的功能頁，返回時回到快捷畫面。
 *
 * @property configScreens 客戶端設定畫面的開啟入口。
 * @property historyScreens 對局歷史畫面的開啟入口。
 * @property statisticsScreens 對局數據畫面的開啟入口。
 * @property ruleCatalogueScreens 規則一覽畫面的開啟入口。
 * @property guideScreens 「如何開始」畫面的開啟入口。
 * @property serverConfigScreens 伺服器設定畫面的開啟入口，只提供給可以調整的玩家。
 */
class MahjongHandbookScreenController internal constructor(
    private val configScreens: MahjongClientConfigScreenController,
    private val historyScreens: HistoryScreenController,
    private val statisticsScreens: PlayerStatisticsScreenController,
    private val ruleCatalogueScreens: RuleCatalogueScreenController,
    private val guideScreens: GuideScreenController,
    private val serverConfigScreens: ServerConfigScreenController,
) {
    /** 開啟麻將手冊的按鍵，預設分號。 */
    private lateinit var openKeyBinding: KeyMapping

    /** 是否已完成事件註冊。 */
    private var registered = false

    /** 指令要求開啟、等待下一個 client tick 開啟。 */
    private var openRequested = false

    /**
     * 註冊按鍵、client tick 與使用物品事件。只能在 client entrypoint 呼叫一次。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        if (registered) return
        registered = true
        openKeyBinding = events.registerKeyMapping(
            mapping = KeyMapping(
                MinecraftHandbookScreenKeys.OPEN_KEY,
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_SEMICOLON,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        events.onClientTickEnd(::tick)
        events.onClientUseItem { player, _, hand ->
            val stack = player.getItemInHand(hand)
            if (stack.`is`(ModItems.MAHJONG_HANDBOOK)) {
                open(Minecraft.getInstance())
                InteractionResultHolder.success(stack)
            } else {
                InteractionResultHolder.pass(stack)
            }
        }
    }

    /** 從指令開啟快捷畫面。延到下一個 client tick，避免指令執行後關閉聊天畫面時一併關掉快捷畫面。 */
    fun openFromCommand() {
        openRequested = true
    }

    /**
     * 開啟指令要求的快捷畫面，並消耗按鍵事件。其他畫面開啟時按鍵不搶占使用者輸入。
     *
     * @param client 本次 tick 的客戶端。
     */
    private fun tick(client: Minecraft) {
        if (openRequested) {
            openRequested = false
            if (client.level != null) open(client)
        }
        while (openKeyBinding.consumeClick()) {
            if (client.screen == null) open(client)
        }
    }

    /**
     * 開啟快捷畫面。
     *
     * @param client 要開啟畫面的客戶端。
     */
    private fun open(client: Minecraft) {
        client.setScreen(HandbookScreen(entries = entries(), openHint = ::openHint))
    }

    /** 依顯示順序排列的入口。 */
    private fun entries(): List<HandbookEntry> = listOfNotNull(
        HandbookEntry(
            icon = ItemStack(ModBlocks.woodenMahjongTable),
            titleKey = MinecraftHandbookScreenKeys.GUIDE,
            descriptionKey = MinecraftHandbookScreenKeys.GUIDE_DESCRIPTION,
            open = guideScreens::openFrom,
        ),
        HandbookEntry(
            icon = ItemStack(ModItems.MAHJONG_RULERS.getValue(MahjongRulerColor.CLEAR)),
            titleKey = MinecraftHandbookScreenKeys.RULE_CATALOGUE,
            descriptionKey = MinecraftHandbookScreenKeys.RULE_CATALOGUE_DESCRIPTION,
            open = ruleCatalogueScreens::openFrom,
        ),
        HandbookEntry(
            icon = ItemStack(Items.WRITABLE_BOOK),
            titleKey = MinecraftHandbookScreenKeys.HISTORY,
            descriptionKey = MinecraftHandbookScreenKeys.HISTORY_DESCRIPTION,
            open = historyScreens::openFrom,
        ),
        HandbookEntry(
            icon = ItemStack(Items.FILLED_MAP),
            titleKey = MinecraftHandbookScreenKeys.STATISTICS,
            descriptionKey = MinecraftHandbookScreenKeys.STATISTICS_DESCRIPTION,
            open = statisticsScreens::openFrom,
        ),
        HandbookEntry(
            icon = ItemStack(Items.COMPARATOR),
            titleKey = MinecraftHandbookScreenKeys.CLIENT_CONFIG,
            descriptionKey = MinecraftHandbookScreenKeys.CLIENT_CONFIG_DESCRIPTION,
            open = configScreens::openFrom,
        ),
        HandbookEntry(
            icon = ItemStack(Items.COMMAND_BLOCK),
            titleKey = MinecraftServerConfigScreenKeys.OPEN,
            descriptionKey = MinecraftServerConfigScreenKeys.OPEN_DESCRIPTION,
            requirementKey = MinecraftServerConfigScreenKeys.REQUIREMENT,
            open = serverConfigScreens::open,
        ).takeIf { serverConfigScreens.isPermitted() },
    )

    /** 依目前的按鍵綁定產生開啟方式的提示。按鍵名稱以黃色標出，不加括號，綁定符號鍵時也看得清楚。 */
    private fun openHint(): Component = if (openKeyBinding.isUnbound) {
        Component.translatable(MinecraftHandbookScreenKeys.OPEN_HINT_UNBOUND)
    } else {
        Component.translatable(MinecraftHandbookScreenKeys.OPEN_HINT, openKeyBinding.translatedKeyMessage.copy().withStyle(ChatFormatting.YELLOW))
    }
}
