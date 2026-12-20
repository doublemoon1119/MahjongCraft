package com.doublemoon1119.mahjongcraft.format.persistence.migration

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** 升級鏈的版本檢查與逐步執行。 */
class ConsecutiveMigrationsTest {
    /** 目前版本的資料不經過任何一步。 */
    @Test
    fun `current data passes through without running a step`() {
        val chain = ConsecutiveMigrations<List<Int>>(formatName = "test", currentVersion = 2, steps = mapOf(1 to { fail() }))

        assertEquals(listOf(0), chain.migrate(version = 2, value = listOf(0)))
    }

    /** 舊資料依來源版本逐步升級到目前版本。 */
    @Test
    fun `older data runs every step in order`() {
        val chain = ConsecutiveMigrations<List<Int>>(
            formatName = "test",
            currentVersion = 3,
            steps = mapOf(1 to { it + 1 }, 2 to { it + 2 }),
        )

        assertEquals(listOf(0, 1, 2), chain.migrate(version = 1, value = listOf(0)))
        assertEquals(listOf(0, 2), chain.migrate(version = 2, value = listOf(0)))
    }

    /** 較新版本的資料被拒絕，錯誤帶出格式名稱與兩個版本。 */
    @Test
    fun `newer data is refused with the format name`() {
        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> {
            ConsecutiveMigrations<Int>(formatName = "test format", currentVersion = 2).migrate(version = 3, value = 0)
        }

        assertEquals("test format", failure.formatName)
        assertEquals(3, failure.version)
        assertEquals(2, failure.currentVersion)
    }

    /** 小於第一版的版本被拒絕。 */
    @Test
    fun `a version below the first one is refused`() {
        val failure = assertFailsWith<InvalidPersistenceSchemaVersionException> {
            ConsecutiveMigrations<Int>(formatName = "test", currentVersion = 1).migrate(version = 0, value = 0)
        }

        assertEquals(0, failure.version)
    }

    /** 中間缺一步時，在執行任何一步之前就拒絕，錯誤指出缺少的那一步。 */
    @Test
    fun `a gap is refused before any step runs`() {
        var ran = 0
        val chain = ConsecutiveMigrations<Int>(formatName = "test", currentVersion = 3, steps = mapOf(1 to { ran++ }))

        val failure = assertFailsWith<MissingPersistenceMigrationException> { chain.migrate(version = 1, value = 0) }

        assertEquals(2, failure.sourceVersion)
        assertEquals(3, failure.targetVersion)
        assertEquals(0, ran)
    }

    /** 來源版本不在第一版與目前版本之間的步驟無法登記。 */
    @Test
    fun `a step outside the chain cannot be registered`() {
        assertFailsWith<IllegalArgumentException> {
            ConsecutiveMigrations<Int>(formatName = "test", currentVersion = 2, steps = mapOf(2 to { it }))
        }
    }

    /** JSON 升級後版本欄位改成目前版本。 */
    @Test
    fun `migrated JSON carries the current version`() {
        val chain = ConsecutiveMigrations(
            formatName = "test",
            currentVersion = 2,
            steps = mapOf(
                pair = 1 to { document: JsonObject ->
                    buildJsonObject {
                        put("version", 1)
                        put("renamed", document.getValue("old"))
                    }
                },
            ),
        )

        val saved = buildJsonObject {
            put("version", 1)
            put("old", "value")
        }

        val migrated = chain.migrateJson(saved, versionKey = "version")

        assertEquals(
            expected = buildJsonObject {
                put("version", 2)
                put("renamed", "value")
            },
            actual = migrated,
        )
    }

    /** 讀不到整數版本的 JSON 原樣回傳，交給之後的解碼回報格式錯誤。 */
    @Test
    fun `JSON without a readable version is returned unchanged`() {
        val chain = ConsecutiveMigrations<JsonObject>(formatName = "test", currentVersion = 2)
        val missing = buildJsonObject { put("other", 1) }
        val text = buildJsonObject { put("version", JsonPrimitive("1")) }

        assertSame(missing, chain.migrateJson(missing, versionKey = "version"))
        assertSame(text, chain.migrateJson(text, versionKey = "version"))
    }

    /**
     * 不該被執行的步驟。
     *
     * @return 不會回傳。
     */
    private fun fail(): Nothing = throw AssertionError("No step may run")
}
