package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration

/** [tomlDateTimeTypes] 找出結構中任何深度的日期時間型別。 */
class TomlDateTimeTypesTest {
    /** 巢狀與可為 null 的欄位都會找到，其他型別不列入。 */
    @Test
    fun `finds date time types at any depth`() {
        val nested = buildClassSerialDescriptor("Nested") {
            element("date", PrimitiveSerialDescriptor("kotlinx.datetime.LocalDate", PrimitiveKind.STRING).nullable)
            element("name", String.serializer().descriptor)
        }
        val root = buildClassSerialDescriptor("Root") {
            element("nested", nested)
            // 標準函式庫內建 Instant 的序列化名稱不能再用於原始型別結構，這裡以同名的類別結構代替。
            element("at", buildClassSerialDescriptor("kotlin.time.Instant"))
            element("timeout", Duration.serializer().descriptor)
        }

        assertEquals(setOf("kotlin.time.Instant", "kotlinx.datetime.LocalDate"), root.tomlDateTimeTypes())
    }
}
