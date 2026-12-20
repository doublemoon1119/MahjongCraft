package com.doublemoon1119.mahjongcraft.platform.minecraft.showcase

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcasePalette
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
/** 宣告式役滿展示 registry 與 definition 邊界測試。 */
class WinCelebrationShowcaseRegistryTest {

    /** cue key 快照包含所有已登記的 definition，且不允許呼叫端修改 registry。 */
    @Test
    fun `exposes registered cue key snapshot`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply {
            register(definition(cueKey = "test:built_in"))
            register(definition())
        }
        val snapshot = registry.cueKeys

        assertEquals(true, "test:built_in" in snapshot)
        assertEquals(true, "test:cue" in snapshot)
        registry.register(
            definition = WinCelebrationShowcaseDefinition(
                cueKey = "test:later",
                titleTranslationKey = "showcase.test.later",
                titleImageResourceId = "test:textures/showcase/later.png",
                palette = ShowcasePalette(primary = -1, secondary = -1, accent = -1),
            ),
        )
        assertEquals(false, "test:later" in snapshot)
        assertEquals(true, "test:later" in registry.cueKeys)
    }

    /** cue key 必須是 namespaced ID。 */
    @Test
    fun `rejects cue keys that are not namespaced`() {
        assertFailsWith<IllegalArgumentException> { definition(cueKey = "") }
        assertFailsWith<IllegalArgumentException> { definition(cueKey = "big_four_winds") }
    }

    /** 第三方展示時間限制為四至十二秒。 */
    @Test
    fun `validates extension duration range`() {
        assertFailsWith<IllegalArgumentException> { definition(durationTicks = 79) }
        assertFailsWith<IllegalArgumentException> { definition(durationTicks = 241) }
    }

    /** 多個展示理由時挑優先序最高的已登記定義，略過未登記的理由。 */
    @Test
    fun `selects highest priority registered definition`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply {
            register(definition(cueKey = "test:low", priority = 1))
            register(definition(cueKey = "test:high", priority = 2))
        }

        assertEquals(expected = "test:high", actual = registry.select(listOf("test:low", "test:high"))?.cueKey)
        assertEquals(expected = "test:low", actual = registry.select(listOf("unknown:cue", "test:low"))?.cueKey)
        assertNull(registry.select(listOf("unknown:cue")))
        assertNull(registry.select(emptyList()))
    }

    /** 沒有指定時，展示會讓仍在本局中的玩家等它播完。 */
    @Test
    fun `pauses continuing round by default`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { register(definition()) }

        assertEquals(true, definition().pausesContinuingRound)
        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("test:cue"))))
    }

    /** 只有不要求等待的展示時不暫停。任何一位贏家的展示要求等待時就暫停。 */
    @Test
    fun `pauses continuing round when any selected definition requires it`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply {
            register(definition(cueKey = "test:quiet", pausesContinuingRound = false))
            register(definition(cueKey = "test:loud"))
        }

        assertEquals(false, registry.pausesContinuingRound(listOf(listOf("test:quiet"), emptyList())))
        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("test:quiet"), listOf("test:loud"))))
        assertEquals(false, registry.pausesContinuingRound(listOf(emptyList(), emptyList())))
    }

    /** 展示理由選不出已登記的定義時不播放展示，也不暫停。 */
    @Test
    fun `does not pause continuing round for unregistered cues`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { register(definition()) }

        assertEquals(false, registry.pausesContinuingRound(listOf(listOf("unknown:cue"))))
    }

    /** 優先序相同時以穩定識別碼排序，不受要求順序影響。 */
    @Test
    fun `breaks priority ties by stable cue id`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply {
            register(definition(cueKey = "test:first"))
            register(definition(cueKey = "test:second"))
        }

        assertEquals("test:first", registry.select(listOf("test:second", "test:first"))?.cueKey)
    }

    /** registry 凍結後不得再加入 definition。 */
    @Test
    fun `rejects registration after freeze`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { freeze() }

        assertFailsWith<IllegalStateException> { registry.register(definition()) }
    }

    /**
     * 建立測試展示定義。
     *
     * @param durationTicks 展示長度。
     * @param cueKey 展示理由識別碼。
     * @param pausesContinuingRound 展示期間是否暫停續局。
     * @param priority 挑選優先序。
     * @return 使用固定標題、貼圖與配色的展示定義。
     */
    private fun definition(
        durationTicks: Int = 160,
        cueKey: String = "test:cue",
        pausesContinuingRound: Boolean = true,
        priority: Int = 0,
    ): WinCelebrationShowcaseDefinition = WinCelebrationShowcaseDefinition(
        cueKey = cueKey,
        titleTranslationKey = "showcase.test.cue",
        titleImageResourceId = "test:textures/showcase/cue.png",
        palette = ShowcasePalette(primary = -1, secondary = -1, accent = -1),
        showcaseDurationTicks = durationTicks,
        pausesContinuingRound = pausesContinuingRound,
        priority = priority,
    )
}
