package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCleanupPreview
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCleanupReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCleanupReport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryDiskUsage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryRetentionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryStorageSnapshot
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** 驗證歷史管理指令的可見數字、分類懸停與安全容量格式。 */
class HistoryManagementChatFormattingTest {
    @BeforeTest
    fun bootstrapMinecraft() {
        MinecraftTestBootstrap.ensure()
    }

    /** 用量訊息直接顯示四類場數、磁碟摘要、更新時間與過期標記。 */
    @Test
    fun `storage message exposes visible counts disk time and stale marker`() {
        val message = historyStorageMessage(snapshot(), stale = true)

        assertTrue(message.string.contains("3"))
        assertTrue(message.string.contains("2"))
        assertTrue(message.string.contains("1.00 MiB"))
        assertTrue(message.string.contains("1048576 bytes"))
        assertTrue(message.string.contains("2026-01-01T00:00:00Z"))
        assertTrue(message.string.contains("stale", ignoreCase = true))
        assertEquals(4, message.siblings.count { it.style.hoverEvent != null })
        assertTrue(message.string.length < 1000, "Visible storage output must remain concise")
    }

    /** 四個場次分類各自擁有短懸停內容，不把所有欄位集中到單一提示。 */
    @Test
    fun `storage message has four independent category hovers`() {
        val message = historyStorageMessage(snapshot())
        val labels = message.siblings.filter { it.style.hoverEvent != null }

        assertEquals(4, labels.size)
        labels.forEach { label ->
            val hover = assertNotNull(label.style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT))
            assertTrue(hover.string.length < 500, "Each category hover must remain short")
        }
    }

    /** 清理預覽顯示候選場數與邏輯資料量，不誤稱為已移除場次或確定回收空間。 */
    @Test
    fun `cleanup preview distinguishes candidates from freed disk`() {
        val preview = HistoryCleanupPreview(
            countsByReason = mapOf(HistoryCleanupReason.EXPIRED to 2L),
            logicalBytes = 4096L,
            disk = HistoryDiskUsage(1024L, 2048L, 1024L),
            additionalCandidateCount = 3L,
            additionalLogicalBytes = 8192L,
            policy = policy(),
            evaluatedAt = Instant.parse("2026-01-01T00:00:00Z"),
        )

        val message = historyCleanupPreviewMessage(preview)

        assertTrue(message.string.contains("2"))
        assertTrue(message.string.contains("4.00 KiB") || message.string.contains("4096 bytes"))
        assertTrue(message.string.contains("3"))
        assertTrue(message.string.contains("logical", ignoreCase = true) || message.string.contains("候選"))
        assertTrue(message.string.length < 1000, "Visible cleanup preview must remain concise")
        assertCleanupLabelColors(
            message = message,
            keys = setOf(
                MinecraftConfigCommandKeys.HISTORY_CANDIDATE_MATCHES,
                MinecraftConfigCommandKeys.HISTORY_LOGICAL_BYTES,
                MinecraftConfigCommandKeys.HISTORY_ADDITIONAL_CANDIDATES,
            ),
        )
        assertEquals(ChatFormatting.GREEN.color, message.siblings.first { it.string == "2" }.style.color?.value)
        assertEquals(ChatFormatting.YELLOW.color, message.siblings.first { it.string == "3" }.style.color?.value)
    }

    /** 清理報告保留部分完成狀態，並顯示正的 signed 磁碟變化。 */
    @Test
    fun `cleanup report preserves partial state and signed disk growth`() {
        val report = HistoryCleanupReport(
            removedMatches = 2L,
            diskBefore = HistoryDiskUsage(1024L, 0L, 0L),
            diskAfter = HistoryDiskUsage(2048L, 0L, 0L),
            storageAvailable = false,
            recoveryBusy = true,
            recoveryContinuing = null,
            incrementalSupported = false,
            completed = false,
        )

        val message = historyCleanupReportMessage(report)

        assertTrue(message.string.contains("+"))
        assertTrue(message.string.contains("partial", ignoreCase = true) || message.string.contains("部分"))
        assertTrue(message.string.contains("2"))
        assertTrue(message.string.length < 800, "Visible cleanup result must remain concise")
        assertCleanupLabelColors(
            message = message,
            keys = setOf(
                MinecraftConfigCommandKeys.HISTORY_REMOVED_MATCHES,
                MinecraftConfigCommandKeys.HISTORY_NET_DISK_CHANGE,
                MinecraftConfigCommandKeys.HISTORY_RESULT_STATE,
            ),
        )
        assertEquals(ChatFormatting.GREEN.color, message.siblings.first { it.string == "2" }.style.color?.value)
    }

    /** 用完回收上限時，清理報告列出背景會繼續回收。 */
    @Test
    fun `cleanup report shows that recovery continues in the background`() {
        val report = HistoryCleanupReport(
            removedMatches = 0L,
            diskBefore = HistoryDiskUsage(4096L, 0L, 0L),
            diskAfter = HistoryDiskUsage(3072L, 0L, 0L),
            storageAvailable = false,
            recoveryBusy = false,
            recoveryContinuing = true,
            incrementalSupported = true,
            completed = true,
        )

        val entry = historyCleanupReportEntries(report).single { (it.name.contents as? TranslatableContents)?.key == MinecraftConfigCommandKeys.HISTORY_RECOVERY_CONTINUING }

        assertEquals(MinecraftConfigCommandKeys.HISTORY_YES, (entry.displayedValue.contents as? TranslatableContents)?.key)
    }

    /**
     * 驗證條列名稱與符號使用灰色，而 mod 前綴仍使用金色。
     *
     * @param message 受測的 preview 或 run 訊息。
     * @param keys 預期出現的條列項目名稱。
     */
    private fun assertCleanupLabelColors(message: Component, keys: Set<String>) {
        assertEquals(ChatFormatting.GOLD.color, message.style.color?.value)
        val labels = message.siblings.filter { (it.contents as? TranslatableContents)?.key in keys }
        assertEquals(keys.size, labels.size)
        labels.forEach { assertEquals(ChatFormatting.GRAY.color, it.style.color?.value) }
        val bullets = message.siblings.filter { it.string == "\n  • " }
        assertEquals(keys.size, bullets.size)
        bullets.forEach { assertEquals(ChatFormatting.GRAY.color, it.style.color?.value) }
    }

    /**
     * 建立具有固定磁碟與政策值的測試快照。
     *
     * @return 各類場次數、佇列數與磁碟用量皆固定的儲存摘要。
     */
    private fun snapshot(): HistoryStorageSnapshot = HistoryStorageSnapshot(
        completedMatchCount = 3L,
        activeMatchCount = 2L,
        partialMatchCount = 1L,
        unknownMatchCount = 0L,
        pendingSqlEventCount = 4L,
        pendingOutboxEventCount = 5L,
        tombstoneCount = 6L,
        disk = HistoryDiskUsage(1048576L, 0L, 0L),
        policy = policy(),
        updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
    )

    /**
     * 建立不限制場數與天數的固定保留政策。
     *
     * @return 保留政策設定，磁碟上限為 16 MiB。
     */
    private fun policy(): HistoryRetentionPolicy = HistoryRetentionPolicy(
        includeInterruptedMatches = false,
        maxMatches = 0,
        retentionDuration = 0.days,
        maxDiskBytes = 16L * 1024 * 1024,
    )
}
