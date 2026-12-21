package com.doublemoon1119.mahjongcraft.format.persistence.component

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoVersioning
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.UnregisteredPersistenceTypeException
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.isRiichiDeclaration
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 驗證組件保存不吞掉未知資料，也不混淆牌張與捨牌紀錄。 */
class ComponentPersistenceRegistryTest {
    /** 多種已登記組件經過實際 JSON 編解碼後仍保留原值。 */
    @Test
    fun `registered components survive serialized round trip`() {
        val registry = registry()
        val playerId = Uuid.random()
        val original = ComponentSet.EMPTY
            .with(BuiltInTileComponents.FACE_ACCESS, TileFaceAccess.Players(setOf(playerId)))
            .with(BuiltInTileComponents.POSE, TilePose.FACE_DOWN)
            .with(BuiltInTileComponents.APPEARANCE, "example:readable")
            .with(BuiltInTileComponents.TRANSPARENT, Unit)
        val encoded = registry.encode(original)
        val restored = encoded.map { dto -> persistenceJson.decodeFromString(TypedPersistenceDto.serializer(), persistenceJson.encodeToString(TypedPersistenceDto.serializer(), dto)) }
        assertEquals(original, registry.decode(restored))
        assertEquals(encoded.map { it.typeKey }.sorted(), encoded.map { it.typeKey })
    }

    /** 贏家手牌的擺法與公開範圍存檔後原樣還原。 */
    @Test
    fun `winner hand survives serialized round trip`() {
        val registry = registry()
        WinnerHandPose.entries.forEach { pose ->
            WinnerHandAudience.entries.filter { pose != WinnerHandPose.REVEALED || it == WinnerHandAudience.EVERYONE }.forEach { audience ->
                val original = ComponentSet.EMPTY.with(BuiltInPlayerComponents.WINNER_HAND, WinnerHand(pose, audience))
                val restored = registry.encode(original).map { dto ->
                    persistenceJson.decodeFromString(TypedPersistenceDto.serializer(), persistenceJson.encodeToString(TypedPersistenceDto.serializer(), dto))
                }
                assertEquals(original, registry.decode(restored))
            }
        }
    }

    /** 未知或重複的組件不能被忽略，錯誤資料也不能還原為空組件。 */
    @Test
    fun `unknown duplicate and invalid component values are rejected`() {
        val registry = registry()
        val saved = registry.encode(ComponentSet.EMPTY.with(BuiltInTileComponents.POSE, TilePose.FACE_UP)).single()
        assertFailsWith<UnregisteredPersistenceTypeException> { registry.decode(listOf(saved.copy(typeKey = "missing:component"))) }
        assertFailsWith<IllegalArgumentException> { registry.decode(listOf(saved, saved)) }
        val invalid = persistenceJson.decodeFromString(TypedPersistenceDto.serializer(), """{"typeKey":"mahjongcraft:tile/face_access","payload":{"kind":"PUBLIC","playerIds":["${Uuid.random()}"]}}""")
        assertFailsWith<IllegalArgumentException> { registry.decode(listOf(invalid)) }
    }

    /** 被鳴走的立直牌仍保留紀錄標記，但牌張本身不取得該組件。 */
    @Test
    fun `taken riichi declaration remains a record component after persistence`() {
        val registry = registry()
        val tile = IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Character, 1))
        val original = RiichiDiscardPile().discard(DiscardEntry(tile, components = RiichiDiscardComponents.declaration())).takeLast()
        val restored = original.toPersistenceDto(registry).toDomain(registry)
        val entry = restored.entries.single()
        assertTrue(entry.isTaken)
        assertTrue(entry.isRiichiDeclaration)
        assertEquals(original.entries.single().publicMarkerIds, entry.publicMarkerIds)
        assertTrue(entry.tile.components.isEmpty)
        assertEquals(BuiltInComponentOwners.DISCARD_ENTRY, RiichiDiscardComponents.RIICHI_DECLARED.target)
        assertFailsWith<IllegalArgumentException> { tile.copy(components = entry.components) }
        assertFalse(DiscardEntry(tile).isRiichiDeclaration)
    }

    /** 凍結與重複登記都會拒絕修改。 */
    @Test
    fun `persistence definitions cannot be replaced or registered after freeze`() {
        val registry = registry()
        assertFailsWith<IllegalArgumentException> { registerBuiltInComponentPersistence(registry) }
        registry.freeze()
        assertFailsWith<IllegalStateException> { registerBuiltInComponentPersistence(registry) }
    }

    /** 組件保存資料記錄登記的版本，舊版先升級，較新版本被拒絕。 */
    @Test
    fun `component payloads carry and upgrade their version`() {
        val registry = ComponentPersistenceRegistry().apply {
            register(
                definition = ComponentPersistenceDefinition(
                    component = BuiltInTileComponents.APPEARANCE,
                    serializer = AppearanceDto.serializer(),
                    toDto = { AppearanceDto(it) },
                    toDomain = { it.id },
                    versioning = PersistenceDtoVersioning.of(currentVersion = 2) {
                        step(fromVersion = 1) { payload -> JsonObject(payload - "name" + ("id" to payload.getValue("name"))) }
                    },
                ),
            )
        }
        val original = ComponentSet.EMPTY.with(BuiltInTileComponents.APPEARANCE, "example:readable")
        val older = TypedPersistenceDto(
            typeKey = BuiltInTileComponents.APPEARANCE.id,
            payload = JsonObject(mapOf("name" to JsonPrimitive("example:readable"))),
        )

        assertEquals(2, registry.encode(original).single().typeVersion)
        assertEquals(original, registry.decode(listOf(older)))
        assertFailsWith<UnsupportedPersistenceSchemaVersionException> { registry.decode(listOf(registry.encode(original).single().copy(typeVersion = 3))) }
    }

    /** 同一份存檔混有舊版與目前版本的組件時各自升級，每一步只執行一次；後面的步驟失敗時整份都不還原。 */
    @Test
    fun `mixed component versions upgrade in order and a failing later step restores nothing`() {
        val trace = mutableListOf<Int>()
        var failing = false
        val registry = ComponentPersistenceRegistry().apply {
            register(
                definition = ComponentPersistenceDefinition(
                    component = BuiltInTileComponents.POSE,
                    serializer = AppearanceDto.serializer(),
                    toDto = { AppearanceDto(it.name) },
                    toDomain = { TilePose.valueOf(it.id) },
                ),
            )
            register(
                definition = ComponentPersistenceDefinition(
                    component = BuiltInTileComponents.APPEARANCE,
                    serializer = AppearanceDto.serializer(),
                    toDto = { AppearanceDto(it) },
                    toDomain = { it.id },
                    versioning = PersistenceDtoVersioning.of(currentVersion = 3) {
                        step(fromVersion = 1) { payload -> JsonObject(mapOf("title" to payload.getValue("name"))).also { trace += 1 } }
                        step(fromVersion = 2) { payload ->
                            check(!failing) { "step failed after ${payload.keys}" }
                            JsonObject(mapOf("id" to payload.getValue("title"))).also { trace += 2 }
                        }
                    },
                ),
            )
        }
        val older = saved(BuiltInTileComponents.APPEARANCE.id, """{"name":"example:readable"}""")
        val pose = registry.encode(ComponentSet.EMPTY.with(BuiltInTileComponents.POSE, TilePose.FACE_DOWN)).single()
        val expected = ComponentSet.EMPTY.with(BuiltInTileComponents.POSE, TilePose.FACE_DOWN).with(BuiltInTileComponents.APPEARANCE, "example:readable")

        assertEquals(expected, registry.decode(listOf(older, pose)))
        assertEquals(listOf(1, 2), trace)

        failing = true
        val failure = assertFailsWith<IllegalStateException> { registry.decode(listOf(pose, older)) }
        assertEquals("step failed after [title]", failure.message)
        assertEquals(listOf(1, 2, 1), trace)
    }

    /**
     * 讀取沒有寫出版本的組件存檔文字，也就是第 1 版。
     *
     * @param typeKey 組件 ID。
     * @param payload 內容的 JSON 文字。
     * @return 存檔資料。
     */
    private fun saved(typeKey: String, payload: String): TypedPersistenceDto = persistenceJson.decodeFromString(TypedPersistenceDto.serializer(), """{"typeKey":"$typeKey","payload":$payload}""")

    /**
     * 測試用的外觀保存 DTO。
     *
     * @property id 外觀 ID。
     */
    @Serializable
    private data class AppearanceDto(val id: String)

    /** 建立和正式擴充相同的組件保存登記。 */
    private fun registry(): ComponentPersistenceRegistry = ComponentPersistenceRegistry().apply {
        registerBuiltInComponentPersistence(this)
        register(
            definition = ComponentPersistenceDefinition(
                component = RiichiDiscardComponents.RIICHI_DECLARED,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
    }
}
