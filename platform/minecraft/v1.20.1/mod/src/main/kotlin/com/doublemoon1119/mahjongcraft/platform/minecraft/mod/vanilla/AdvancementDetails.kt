package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgeKind
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.AdvancementProgress
import net.minecraft.advancements.DisplayInfo
import net.minecraft.advancements.FrameType
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.world.item.ItemStack

/**
 * 進度所在分頁最上層進度的識別碼。
 *
 * @param server 載入進度的伺服器。
 * @param advancement 進度。
 * @return 識別碼。進度已經不在載入的內容中時為 null。
 */
@Suppress("UNUSED_PARAMETER")
fun rootAdvancementId(server: MinecraftServer, advancement: Advancement): ResourceLocation? = advancement.root.id

/**
 * 進度的顯示內容。
 *
 * @param advancement 進度。
 * @return 顯示內容。不顯示的進度為 null。
 */
fun displayOf(advancement: Advancement): DisplayInfo? = advancement.display

/** 顯示為徽章時的種類。一般類的進度為 null。 */
val DisplayInfo.badgeKind: StatisticsBadgeKind?
    get() = when (frame) {
        FrameType.CHALLENGE -> StatisticsBadgeKind.CHALLENGE
        FrameType.GOAL -> StatisticsBadgeKind.GOAL
        else -> null
    }

/** 最後達成一項條件的 UTC 毫秒時間戳。還沒有達成任何條件時為 null。 */
val AdvancementProgress.lastObtainedAtEpochMillis: Long?
    get() = completedCriteria.mapNotNull { getCriterion(it)?.obtained?.time }.maxOrNull()

/** 進度的圖示物品。 */
val DisplayInfo.iconStack: ItemStack get() = icon
