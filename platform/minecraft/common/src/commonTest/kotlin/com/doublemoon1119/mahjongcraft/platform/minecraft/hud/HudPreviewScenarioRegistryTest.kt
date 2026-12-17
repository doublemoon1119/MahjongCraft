package com.doublemoon1119.mahjongcraft.platform.minecraft.hud

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** HUD 預覽情境 registry 與定義的邊界測試。 */
class HudPreviewScenarioRegistryTest {
    /** 情境依登記順序排列，識別碼快照與之一致。 */
    @Test
    fun `keeps registration order`() {
        val registry = HudPreviewScenarioRegistryImpl().apply {
            register(definition("test:b"))
            register(definition("test:a"))
        }

        assertEquals(listOf("test:b", "test:a"), registry.scenarios.map { it.id })
        assertEquals(setOf("test:b", "test:a"), registry.registrationKeys)
    }

    /** 重複識別碼、沒有命名空間的識別碼，以及凍結後的登記都會失敗。 */
    @Test
    fun `rejects duplicates, unnamespaced ids and late registration`() {
        val registry = HudPreviewScenarioRegistryImpl().apply { register(definition("test:a")) }

        assertFailsWith<IllegalArgumentException> { registry.register(definition("test:a")) }
        assertFailsWith<IllegalArgumentException> { registry.register(definition("plain")) }
        registry.freeze()
        assertFailsWith<IllegalStateException> { registry.register(definition("test:b")) }
    }

    /** 宣告選牌範例取依登記順序第一個帶標記的情境。 */
    @Test
    fun `finds the first declaration tile choice scenario`() {
        val registry = HudPreviewScenarioRegistryImpl()
        assertNull(registry.firstDeclarationTileChoiceScenario())

        registry.register(definition("test:plain"))
        registry.register(definition("test:first", declarationTileChoiceActionId = ACTION_ID))
        registry.register(definition("test:second", declarationTileChoiceActionId = ACTION_ID))

        assertEquals("test:first", registry.firstDeclarationTileChoiceScenario()?.id)
    }

    /** 定義至少要有一張動作卡；宣告選牌動作必須正好是其中一張、卡上有牌；鳴取牌索引必須落在牌列中。 */
    @Test
    fun `validates definitions`() {
        assertFailsWith<IllegalArgumentException> { definition("test:a", actions = emptyList()) }
        assertFailsWith<IllegalArgumentException> { definition("test:a", declarationTileChoiceActionId = "test:other") }
        assertFailsWith<IllegalArgumentException> {
            definition("test:a", actions = listOf(HudPreviewAction(ACTION_ID, emptyList())), declarationTileChoiceActionId = ACTION_ID)
        }
        assertFailsWith<IllegalArgumentException> {
            definition(
                id = "test:a",
                actions = listOf(HudPreviewAction(ACTION_ID, listOf("m1")), HudPreviewAction(ACTION_ID, listOf("m2"))),
                declarationTileChoiceActionId = ACTION_ID,
            )
        }
        assertFailsWith<IllegalArgumentException> { HudPreviewAction(ACTION_ID, listOf("m1"), claimedTileIndex = 1) }
    }

    private companion object {
        /** 測試動作的識別碼。 */
        const val ACTION_ID: String = "test:declare"

        /**
         * 建立測試情境。
         *
         * @param id 情境識別碼。
         * @param actions 動作卡。
         * @param declarationTileChoiceActionId 宣告選牌動作。
         * @return 情境定義。
         */
        fun definition(
            id: String,
            actions: List<HudPreviewAction> = listOf(HudPreviewAction(ACTION_ID, listOf("m1", "m2"))),
            declarationTileChoiceActionId: String? = null,
        ): HudPreviewScenarioDefinition = HudPreviewScenarioDefinition(
            id = id,
            translationKey = "test.scenario",
            ruleModuleId = null,
            triggerTileAssetKey = "m1",
            triggerFromLeftPlayer = false,
            actions = actions,
            declarationTileChoiceActionId = declarationTileChoiceActionId,
        )
    }
}
