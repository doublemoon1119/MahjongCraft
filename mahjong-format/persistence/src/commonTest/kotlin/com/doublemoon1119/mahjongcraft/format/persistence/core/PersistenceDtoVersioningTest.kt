package com.doublemoon1119.mahjongcraft.format.persistence.core

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoVersioning
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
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

    /**
     * 第 1 版欄位叫 `count`、第 2 版叫 `total`、第 3 版是目前的 `amount`。
     *
     * @return 三個版本的設定。
     */
    private fun threeVersions(): PersistenceDtoVersioning = PersistenceDtoVersioning.of(currentVersion = 3) {
        step(fromVersion = 1) { payload -> payload.renamed(from = "count", to = "total") }
        step(fromVersion = 2) { payload -> payload.renamed(from = "total", to = "amount") }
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
     * @return 測試型別的定義。
     */
    private fun definition(versioning: PersistenceDtoVersioning) = PersistenceDtoDefinition(
        typeKey = TYPE_KEY,
        domainClass = Value::class,
        serializer = ValueDto.serializer(),
        toDto = { value: Value -> ValueDto(value.amount) },
        toDomain = { dto: ValueDto -> Value(dto.amount) },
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

    /** 測試型別的 type key。 */
    private companion object {
        /** 測試型別的 type key。 */
        const val TYPE_KEY = "example:value"
    }
}
