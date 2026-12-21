package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** 玩家送出的房間操作以固定的名稱傳送，內容原樣還原。 */
class RoomActionDtoTest {
    /** 每種不帶遊戲設定的操作都以自己的名稱傳送。 */
    @Test
    fun `every plain room action keeps its name and content`() {
        val actions = mapOf(
            "create" to RoomActionDto.Create(VENUE),
            "join" to RoomActionDto.Join(VENUE),
            "toggle_ready" to RoomActionDto.ToggleReady(VENUE),
            "start" to RoomActionDto.Start(VENUE),
            "leave" to RoomActionDto.Leave(VENUE),
            "disband" to RoomActionDto.Disband(VENUE),
            "add_ai" to RoomActionDto.AddAi(VENUE, "example:strategy"),
            "change_ai_strategy" to RoomActionDto.ChangeAiStrategy(VENUE, PLAYER, "example:strategy"),
            "kick" to RoomActionDto.Kick(VENUE, PLAYER),
            "allow_participant" to RoomActionDto.AllowParticipant(VENUE, PLAYER),
            "allow_all_participants" to RoomActionDto.AllowAllParticipants(VENUE),
        )

        actions.forEach { (name, action) ->
            val encoded = Json.encodeToString(RoomActionDto.serializer(), action)
            assertEquals(name, Json.parseToJsonElement(encoded).jsonObject.getValue("type").jsonPrimitive.content)
            assertEquals(action, Json.decodeFromString(RoomActionDto.serializer(), encoded))
            assertEquals(VENUE, action.venueId)
        }
    }

    /** 沒有指定策略的加入 AI 操作還原後仍沒有策略。 */
    @Test
    fun `adding an AI without a strategy leaves it unset`() {
        val action: RoomActionDto = RoomActionDto.AddAi(VENUE)

        assertEquals(action, Json.decodeFromString(RoomActionDto.serializer(), Json.encodeToString(RoomActionDto.serializer(), action)))
        assertEquals(action, Json.decodeFromString(RoomActionDto.serializer(), """{"type":"add_ai","venueId":"$VENUE"}"""))
    }

    private companion object {
        /** 測試用場地。 */
        const val VENUE = "00000000-0000-0000-0000-000000000001"

        /** 測試用成員。 */
        const val PLAYER = "00000000-0000-0000-0000-000000000002"
    }
}
