package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.room.AiStrategyReplacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [aiStrategyReplacementFeedback] 的 AI 名稱與內容測試。 */
class AiStrategyReplacementFeedbackTest {
    /** 名稱依序取實體名稱、可翻譯的角色名稱與編號，和房間畫面相同。 */
    @Test
    fun `each replaced AI is named like on the room screen`() {
        val (host, plain, character, named) = List(4) { Uuid.random() }
        val room = Room(
            id = Uuid.random(),
            hostId = host,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(host, character, named, plain),
            aiPlayerStrategyKeys = listOf(character, named, plain).associateWith { "test:new" },
        )
        val definition = AiCharacterDefinition("example:actor", "example.actor", AiCharacterFace.Tile("east"), null, null)

        val feedback = aiStrategyReplacementFeedback(
            room = room,
            replacements = listOf(plain, character, named).map { AiStrategyReplacement(it, previousKey = "test:old", newKey = "test:new") },
            ruleModuleId = "test:rule",
            characters = mapOf(
                character to AiCharacterSnapshot(definition.id, definition),
                named to AiCharacterSnapshot(definition.id, definition, displayName = "Mio"),
            ),
        )

        assertEquals(listOf("AI 1", "Mio"), listOf(feedback[0].aiName, feedback[2].aiName))
        assertEquals(listOf(null, "example.actor", null), feedback.map { it.aiNameTranslationKey })
        assertEquals(
            expected = MinecraftPlayerFeedback.AiStrategyReplaced("AI 1", null, oldStrategyKey = "test:old", newStrategyKey = "test:new", ruleModuleId = "test:rule"),
            actual = feedback[0],
        )
    }
}
