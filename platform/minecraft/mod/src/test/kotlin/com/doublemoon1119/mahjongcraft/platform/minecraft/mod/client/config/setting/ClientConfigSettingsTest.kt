package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證設定檔的每一個欄位都能在指令中列出，除了 HUD 位置以外也都能修改。 */
@OptIn(ExperimentalSerializationApi::class)
class ClientConfigSettingsTest {
    /** 寫出全部欄位，包含與預設相同的值。 */
    private val json = Json { encodeDefaults = true }

    /** 預設設定。 */
    private val defaults = MahjongClientConfigState()

    /** 改動設定檔的任何一個欄位，列出的內容都會跟著改變。新增欄位後忘記列出時失敗。 */
    @Test
    fun `every config field is listed`() {
        val missing = changedFields().filterValues { clientConfigSections(it) == clientConfigSections(defaults) }.keys

        assertEquals(setOf(KEY_HINT_FIELD), missing)
    }

    /** HUD 位置以外的每一個欄位，都能以指令改成另一個值。 */
    @Test
    fun `every field except the positions can be set`() {
        val reachable = ClientConfigSettings.ALL.mapNotNull { it.input }.flatMap { input ->
            tokens(input).map { assertNotNull(input.apply(defaults, it)) }
        }.toSet()

        val missing = changedFields().filterValues { it !in reachable }.keys

        assertEquals(setOf(KEY_HINT_FIELD), missing.filterNot { it.startsWith("hud-layout.") }.toSet())
    }

    /** 修改一項設定只會改變它自己列出的值，選項之間的文字也都不同。讀取與寫入對應到不同欄位時失敗。 */
    @Test
    fun `setting a value changes only its own entry`() {
        ClientConfigSettings.ALL.forEach { setting ->
            val input = setting.input ?: return@forEach
            val results = tokens(input).map { assertNotNull(input.apply(defaults, it)) }

            assertEquals(results.size, results.map(setting.text).distinct().size, input.id)
            ClientConfigSettings.ALL.filter { it !== setting }.forEach { other ->
                assertTrue(results.all { other.text(it) == other.text(defaults) }, "${input.id} changes ${other.nameKey}")
            }
        }
    }

    /** 指令文字不重複，而且不必加引號就能輸入。 */
    @Test
    fun `the command texts are unique and need no quotes`() {
        val inputs = ClientConfigSettings.ALL.mapNotNull { it.input }
        val ids = inputs.map { it.id }

        assertEquals(ids.distinct(), ids)
        assertTrue((ids + inputs.flatMap(::tokens)).all { Regex("[a-z0-9_]+").matches(it) })
        assertTrue(ids.all { ClientConfigSettings.find(it)?.second?.id == it })
        assertNull(ClientConfigSettings.find("decision_panel"))
    }

    /** 不接受沒有的選項與超出範圍的整數。輸入不分大小寫。 */
    @Test
    fun `values outside the choices and the range are rejected`() {
        val (_, wall) = assertNotNull(ClientConfigSettings.find("mouse_mode_wall"))
        val (_, zoom) = assertNotNull(ClientConfigSettings.find("mouse_mode_zoom"))

        assertNull(wall.apply(defaults, "toggle"))
        assertEquals(false, wall.apply(defaults, "OFF")?.mouseMode?.wallEnabled)
        assertNotNull(ClientConfigSettings.find("MOUSE_MODE_WALL"))
        assertEquals(130, zoom.apply(defaults, "130")?.mouseMode?.zoomPercent)
        listOf("59", "131", "near").forEach { assertNull(zoom.apply(defaults, it)) }
    }

    /**
     * 一項設定可以輸入的全部文字。
     *
     * @param input 輸入方式。
     * @return 全部的選項，或範圍內的每一個整數。
     */
    private fun tokens(input: ClientConfigSettingInput): List<String> = when (input) {
        is ClientConfigSettingInput.Choice -> input.options.keys.toList()
        is ClientConfigSettingInput.Number -> input.range.map(Int::toString)
    }

    /**
     * 每次只把一個欄位改成別的值。
     *
     * @return 欄位路徑與改動後的設定。
     */
    private fun changedFields(): Map<String, MahjongClientConfigState> {
        val original = json.encodeToJsonElement(MahjongClientConfigState.serializer(), defaults).jsonObject
        return changedObjects(MahjongClientConfigState.serializer().descriptor, original)
            .mapValues { (_, changed) -> json.decodeFromJsonElement(MahjongClientConfigState.serializer(), changed) }
    }

    /**
     * 逐一改動物件中的欄位，巢狀的設定也展開。
     *
     * @param descriptor 物件的結構。
     * @param original 改動前的物件。
     * @return 欄位路徑與改動後的物件。
     */
    private fun changedObjects(descriptor: SerialDescriptor, original: JsonObject): Map<String, JsonObject> = buildMap {
        repeat(descriptor.elementsCount) { index ->
            val name = descriptor.getElementName(index)
            val field = descriptor.getElementDescriptor(index)
            val value = original.getValue(name)
            if (value is JsonObject) {
                changedObjects(field, value).forEach { (path, changed) -> put("$name.$path", JsonObject(original + (name to changed))) }
            } else {
                put(name, JsonObject(original + (name to changedValue(field, value))))
            }
        }
    }

    /**
     * 與目前不同、而且仍在允許範圍內的值。
     *
     * @param field 欄位的型別。
     * @param value 目前的值。
     * @return 另一個值。
     */
    private fun changedValue(field: SerialDescriptor, value: JsonElement): JsonElement = when (field.kind) {
        PrimitiveKind.BOOLEAN -> JsonPrimitive(!value.jsonPrimitive.boolean)
        PrimitiveKind.INT -> JsonPrimitive(value.jsonPrimitive.int + 1)
        PrimitiveKind.DOUBLE -> JsonPrimitive(UNUSED_POSITION)
        SerialKind.ENUM -> JsonPrimitive((0 until field.elementsCount).map(field::getElementName).first { it != value.jsonPrimitive.content })
        else -> error("Unsupported field type ${field.kind}")
    }

    private companion object {
        /** 用過一次滑鼠模式後由程式關閉的提示，不是玩家的設定。 */
        const val KEY_HINT_FIELD = "mouse-mode.key-hint-enabled"

        /** 沒有任何 HUD 預設使用的位置比例。 */
        const val UNUSED_POSITION = 0.37
    }
}
