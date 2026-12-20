package com.doublemoon1119.mahjongcraft.format.persistence.core

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoVersioning
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.migration.InvalidPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 擴充保存資料的版本：寫出目前版本，讀取時逐步升級，拒絕較新或不完整的版本。 */
class PersistenceDtoVersioningTest {
    /** 第 1 版不寫出版本欄位，沒有版本欄位的資料當成第 1 版讀取。 */
    @Test
    fun `the first version is not written and is assumed when missing`() {
        val registry = registry(PersistenceDtoVersioning.INITIAL)

        val encoded = persistenceJson.encodeToString(TypedPersistenceDto.serializer(), registry.encode(Value(5)))

        assertFalse("typeVersion" in encoded)
        val saved = """{"typeKey":"$TYPE_KEY","payload":{"amount":5}}"""
        assertEquals(Value(5), registry.decode(persistenceJson.decodeFromString(TypedPersistenceDto.serializer(), saved)))
    }

    /** 寫出時記錄登記的目前版本。 */
    @Test
    fun `the registered current version is written`() {
        val registry = registry(threeVersions())

        assertEquals(3, registry.encode(Value(5)).typeVersion)
        assertEquals(Value(5), registry.decode(registry.encode(Value(5))))
    }

    /** 舊版內容依序經過每一步再解碼。 */
    @Test
    fun `an older payload runs every step before it is decoded`() {
        val registry = registry(threeVersions())

        val first = TypedPersistenceDto(typeKey = TYPE_KEY, payload = buildJsonObject { put("count", 5) }, typeVersion = 1)
        val second = TypedPersistenceDto(typeKey = TYPE_KEY, payload = buildJsonObject { put("total", 5) }, typeVersion = 2)

        assertEquals(Value(5), registry.decode(first))
        assertEquals(Value(5), registry.decode(second))
    }

    /** 較新版本的內容被拒絕，錯誤指出 type key。 */
    @Test
    fun `a newer payload is refused with its type key`() {
        val registry = registry(PersistenceDtoVersioning.INITIAL)

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> {
            registry.decode(TypedPersistenceDto(typeKey = TYPE_KEY, payload = buildJsonObject { put("amount", 5) }, typeVersion = 2))
        }

        assertTrue(TYPE_KEY in failure.formatName)
    }

    /** 缺少一步的版本設定在登記時就被拒絕，也不會留下登記。 */
    @Test
    fun `a gap is refused when the type is registered`() {
        val registry = PersistenceDtoRegistry<Value> { emptyPersistenceRegistries() }
        val versioning = PersistenceDtoVersioning.of(currentVersion = 3) { step(fromVersion = 2) { it } }

        val failure = assertFailsWith<MissingPersistenceMigrationException> { registry.register(definition(versioning)) }

        assertEquals(1, failure.sourceVersion)
        assertTrue(registry.registrationKeys.isEmpty())
    }

    /** 同一個來源版本不能有兩步。 */
    @Test
    fun `a duplicate step is refused`() {
        assertFailsWith<IllegalArgumentException> {
            PersistenceDtoVersioning.of(currentVersion = 2) {
                step(fromVersion = 1) { it }
                step(fromVersion = 1) { it }
            }
        }
    }

    /** 每一步只執行一次且依序執行；已是目前版本時不執行任何一步。 */
    @Test
    fun `steps run once in order and not for current payloads`() {
        val trace = mutableListOf<Int>()
        val registry = registry(threeVersions(trace))

        registry.decode(TypedPersistenceDto(typeKey = TYPE_KEY, payload = buildJsonObject { put("count", 5) }, typeVersion = 1))
        assertEquals(listOf(1, 2), trace)
        registry.decode(registry.encode(Value(5)))
        assertEquals(listOf(1, 2), trace)
    }

    /** 後面的步驟失敗時，解碼以那個錯誤結束，不轉成領域物件。 */
    @Test
    fun `a failing later step stops decoding before the converter`() {
        val converted = mutableListOf<ValueDto>()
        val failure = StepFailure()
        val versioning = PersistenceDtoVersioning.of(currentVersion = 3) {
            step(fromVersion = 1) { payload -> payload.renamed(from = "count", to = "total") }
            step(fromVersion = 2) { payload ->
                assertEquals(buildJsonObject { put("total", 5) }, payload)
                throw failure
            }
        }
        val registry = PersistenceDtoRegistry<Value> { emptyPersistenceRegistries() }.apply { register(definition(versioning, converted)) }
        val saved = TypedPersistenceDto(typeKey = TYPE_KEY, payload = buildJsonObject { put("count", 5) }, typeVersion = 1)

        assertSame(failure, assertFailsWith<StepFailure> { registry.decode(saved) })
        assertTrue(converted.isEmpty())
        assertEquals(buildJsonObject { put("count", 5) }, saved.payload)
    }

    /** 版本設定在第一步之後缺一步、或目前版本大於 1 卻沒有任何一步時，登記被拒絕，也不留下登記。 */
    @Test
    fun `incomplete chains are refused when the type is registered`() {
        val laterGap = PersistenceDtoVersioning.of(currentVersion = 3) { step(fromVersion = 1) { it } }
        val noSteps = PersistenceDtoVersioning.of(currentVersion = 2) {}
        val registry = PersistenceDtoRegistry<Value> { emptyPersistenceRegistries() }

        val laterFailure = assertFailsWith<MissingPersistenceMigrationException> { registry.register(definition(laterGap)) }
        val noStepFailure = assertFailsWith<MissingPersistenceMigrationException> { registry.register(definition(noSteps)) }

        assertEquals(listOf(2, 1), listOf(laterFailure.sourceVersion, noStepFailure.sourceVersion))
        assertTrue(registry.registrationKeys.isEmpty())
        assertFailsWith<IllegalStateException> { registry.encode(Value(5)) }
        assertFailsWith<UnregisteredPersistenceTypeException> { registry.decode(registry(PersistenceDtoVersioning.INITIAL).encode(Value(5))) }
    }

    /** 目前版本不是正數，或升級步驟的來源版本不在第 1 版到目前版本之前時，登記被拒絕。 */
    @Test
    fun `invalid versions and step keys are refused when the type is registered`() {
        val registry = PersistenceDtoRegistry<Value> { emptyPersistenceRegistries() }
        val invalid = listOf(
            PersistenceDtoVersioning.of(currentVersion = 0) {},
            PersistenceDtoVersioning.of(currentVersion = 2) { step(fromVersion = 0) { it } },
            PersistenceDtoVersioning.of(currentVersion = 2) {
                step(fromVersion = 1) { it }
                step(fromVersion = 2) { it }
            },
        )

        invalid.forEach { versioning -> assertFailsWith<IllegalArgumentException> { registry.register(definition(versioning)) } }
        assertTrue(registry.registrationKeys.isEmpty())
    }

    /** 已保存的版本不是正數、比目前新，或 type key 未登記時都被拒絕，錯誤指出 type key，也不轉成領域物件。 */
    @Test
    fun `saved records with unusable versions or keys are refused`() {
        val converted = mutableListOf<ValueDto>()
        val registry = PersistenceDtoRegistry<Value> { emptyPersistenceRegistries() }.apply { register(definition(threeVersions(), converted)) }

        listOf(0, -1).forEach { version ->
            val failure = assertFailsWith<InvalidPersistenceSchemaVersionException> { registry.decode(saved(TYPE_KEY, version.toString())) }
            assertTrue(TYPE_KEY in failure.formatName)
        }
        val newer = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { registry.decode(saved(TYPE_KEY, "4")) }
        assertTrue(TYPE_KEY in newer.formatName)
        val unknown = assertFailsWith<UnregisteredPersistenceTypeException> { registry.decode(saved("example:unknown", "3")) }
        assertTrue("example:unknown" in unknown.message.orEmpty())
        assertTrue(converted.isEmpty())
    }

    /** 兩個 type key 各自記錄版本，各自只依自己的升級鏈升級。 */
    @Test
    fun `each type key upgrades on its own chain`() {
        val registry = PersistenceDtoRegistry<Any> { emptyPersistenceRegistries() }.apply {
            register(definition(threeVersions()))
            register(
                definition = PersistenceDtoDefinition(
                    typeKey = OTHER_TYPE_KEY,
                    domainClass = Other::class,
                    serializer = OtherDto.serializer(),
                    toDto = { value: Other -> OtherDto(value.label) },
                    toDomain = { dto: OtherDto -> Other(dto.label) },
                    versioning = PersistenceDtoVersioning.of(currentVersion = 2) { step(fromVersion = 1) { payload -> payload.renamed(from = "name", to = "label") } },
                ),
            )
        }

        assertEquals(listOf(3, 2), listOf(registry.encode(Value(5)).typeVersion, registry.encode(Other("east")).typeVersion))
        assertEquals(Value(5), registry.decode(TypedPersistenceDto(typeKey = TYPE_KEY, payload = buildJsonObject { put("total", 5) }, typeVersion = 2)))
        assertEquals(Other("east"), registry.decode(TypedPersistenceDto(typeKey = OTHER_TYPE_KEY, payload = buildJsonObject { put("name", "east") }, typeVersion = 1)))
        assertEquals(Other("east"), registry.decode(TypedPersistenceDto(typeKey = OTHER_TYPE_KEY, payload = buildJsonObject { put("label", "east") }, typeVersion = 2)))
    }

    /**
     * 解碼一筆已保存的紀錄。
     *
     * @param typeKey 紀錄的 type key。
     * @param version 版本欄位原本的 JSON 文字。
     * @return 解碼出的保存資料。
     */
    private fun saved(typeKey: String, version: String): TypedPersistenceDto = persistenceJson.decodeFromString(
        deserializer = TypedPersistenceDto.serializer(),
        string = """{"typeKey":"$typeKey","payload":{"amount":5},"typeVersion":$version}""",
    )

    /**
     * 第 1 版欄位叫 `count`、第 2 版叫 `total`、第 3 版是目前的 `amount`。
     *
     * @param trace 記下執行過的步驟來源版本。
     * @return 三個版本的設定。
     */
    private fun threeVersions(trace: MutableList<Int> = mutableListOf()): PersistenceDtoVersioning = PersistenceDtoVersioning.of(currentVersion = 3) {
        step(fromVersion = 1) { payload -> payload.renamed(from = "count", to = "total").also { trace += 1 } }
        step(fromVersion = 2) { payload -> payload.renamed(from = "total", to = "amount").also { trace += 2 } }
    }

    /**
     * 建立只登記測試型別的 registry。
     *
     * @param versioning 測試型別的版本設定。
     * @return 測試 registry。
     */
    private fun registry(versioning: PersistenceDtoVersioning): PersistenceDtoRegistry<Value> = PersistenceDtoRegistry<Value> { emptyPersistenceRegistries() }.apply { register(definition(versioning)) }

    /**
     * 建立測試型別的定義。
     *
     * @param versioning 版本設定。
     * @param converted 記下轉成領域物件的 DTO。
     * @return 測試型別的定義。
     */
    private fun definition(versioning: PersistenceDtoVersioning, converted: MutableList<ValueDto> = mutableListOf()) = PersistenceDtoDefinition(
        typeKey = TYPE_KEY,
        domainClass = Value::class,
        serializer = ValueDto.serializer(),
        toDto = { value: Value -> ValueDto(value.amount) },
        toDomain = { dto: ValueDto -> Value(dto.amount).also { converted += dto } },
        versioning = versioning,
    )

    /**
     * 把欄位改名，保留其他欄位。
     *
     * @param from 原本的欄位名稱。
     * @param to 新的欄位名稱。
     * @return 改名後的 JSON 物件。
     */
    private fun JsonObject.renamed(from: String, to: String): JsonObject = JsonObject(this - from + (to to getValue(from)))

    /**
     * 測試用的領域值。
     *
     * @property amount 數值。
     */
    private data class Value(val amount: Int)

    /**
     * 測試用的保存 DTO。
     *
     * @property amount 數值。
     */
    @Serializable
    private data class ValueDto(val amount: Int)

    /**
     * 第二種測試用的領域值。
     *
     * @property label 名稱。
     */
    private data class Other(val label: String)

    /**
     * 第二種測試用的保存 DTO。
     *
     * @property label 名稱。
     */
    @Serializable
    private data class OtherDto(val label: String)

    /** 測試中升級步驟丟出的錯誤。 */
    private class StepFailure : RuntimeException("step failed")

    /** 測試型別的 type key。 */
    private companion object {
        /** 測試型別的 type key。 */
        const val TYPE_KEY = "example:value"

        /** 第二種測試型別的 type key。 */
        const val OTHER_TYPE_KEY = "example:other"
    }
}
