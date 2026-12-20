package com.doublemoon1119.mahjongcraft.example.minecraft

import com.doublemoon1119.mahjongcraft.example.minecraft.presentation.ExampleMinecraftPresentationIds
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigSubmission
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** 以實際範例登記、網路設定、房間更新與保存路徑驗證牌山多選，不只檢查畫面控制項。 */
class ExamplePairingMultiChoiceSubmissionTest {
    /** 範例以同一個擴充入口登記規則與各邊界。 */
    private val extension = ExampleMinecraftMahjongExtension()

    /** 使用正式設定呈現重建客戶端送來的集合，再經房間用例寫入並保存。 */
    @Test
    fun `wall selection passes real submission updates and authoritative persistence`() = runTest {
        val current = GameConfig(ExamplePairingRuleConfig())
        val table = ExtensionTestTable.create(
            extensions = listOf(extension),
            config = current,
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Human),
        )
        val modules = MahjongModuleRegistryImpl().apply(extension::registerRuleModules).apply { freeze() }
        val presentations = GameConfigPresentationRegistryImpl(table::defaultRuleDecision).apply(extension::registerGameConfigPresentations).apply { freeze() }
        val field = assertNotNull(presentations.find(ExamplePairingIds.RULE_MODULE)).fields.single {
            it.id == ExampleMinecraftPresentationIds.WALL_TILE_VALUES_FIELD
        }
        val selectedIds = setOf(ExamplePairingIds.tileValue(2), ExamplePairingIds.tileValue(7))
        val editor = assertIs<GameConfigEditorSpec.MultiChoice>(field.editor)
        assertFalse(editor.accepts(GameConfigPresentationValue.MultiChoiceValue(setOf("another:pairing/tile_2", ExamplePairingIds.tileValue(7)))))
        assertFalse(editor.accepts(GameConfigPresentationValue.MultiChoiceValue(setOf(ExamplePairingIds.tileValue(2)))))
        val draft = assertNotNull(field.update)(current, GameConfigPresentationValue.MultiChoiceValue(selectedIds))
        assertEquals(setOf(2, 7), (draft.ruleConfig as ExamplePairingRuleConfig).wallTileValues)
        assertFailsWith<IllegalArgumentException> {
            assertNotNull(field.update)(current, GameConfigPresentationValue.MultiChoiceValue(setOf("another:pairing/tile_2", ExamplePairingIds.tileValue(7))))
        }
        val submitted = draft.copy(ruleConfig = table.networkRoundTrip(draft.ruleConfig))
        val accepted = assertIs<RoomConfigSubmission.Result.Accepted>(RoomConfigSubmission.review(submitted, current, presentations, modules))
        val updated = assertIs<Outcome.Success<GameConfig>>(table.updateConfig(accepted.config)).value
        assertEquals(updated, table.roomConfig())
        assertEquals(selectedIds, (field.read(updated) as GameConfigPresentationValue.MultiChoiceValue).optionIds)

        table.saveAndReload()
        val restored = assertNotNull(table.roomConfig())
        assertEquals(updated, restored)
        assertEquals(selectedIds, (field.read(restored) as GameConfigPresentationValue.MultiChoiceValue).optionIds)
    }
}
