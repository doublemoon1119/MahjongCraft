package com.doublemoon1119.mahjongcraft.format.persistence.component

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentViewPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoVersioning
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.UnregisteredPersistenceTypeException
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.TileFaceViewPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.migration.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewType
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponentViews
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
/** 已裁切投影的保存驗證，與權威組件的解碼入口分開。 */
class ComponentViewPersistenceRegistryTest {
    /** 牌面與公開特徵可獨立保存，不需要局內 UUID、權威牌張或規則回呼。 */
    @Test
    fun `known face features round trip without tile identity`() {
        val registry = registry()
        val face = TileFaceView(
            tile = Tile.Numeric(Tile.Suit.Dot, 5),
            views = ComponentViewSet.EMPTY.with(RiichiTileComponentViews.RED_DORA, Unit),
            appearanceId = "test:appearance",
        )

        val saved = persistenceJson.encodeToString(TileFaceViewPersistenceDto.serializer(), face.toPersistenceDto(registry))
        val restored = persistenceJson.decodeFromString(TileFaceViewPersistenceDto.serializer(), saved).toDomain(registry)

        assertEquals(face, restored)
        assertFalse(saved.contains("tileId"))
        assertEquals(Unit, restored.views[RiichiTileComponentViews.RED_DORA])
    }

    /** 同一份已裁切資料可包含不同型別的投影，還原後保留原有型別與順序規格。 */
    @Test
    fun `typed projected values retain their definitions`() {
        val registry = registry()
        val views = ComponentViewSet.EMPTY
            .with(RiichiTableComponentViews.POT_POINTS, 2000)
            .with(RiichiTileComponentViews.RED_DORA, Unit)

        assertEquals(views, registry.decode(registry.encode(views)))
    }

    /** 未知與重複投影都拒絕，不能悄悄丟棄原本的公開資料。 */
    @Test
    fun `unknown duplicate and mismatched definitions are rejected`() {
        val registry = registry()
        val views = ComponentViewSet.EMPTY.with(RiichiTileComponentViews.RED_DORA, Unit)
        val saved = registry.encode(views)

        assertFailsWith<UnregisteredPersistenceTypeException> { ComponentViewPersistenceRegistry().decode(saved) }
        assertFailsWith<IllegalArgumentException> { registry.decode(saved + saved) }
        val mismatched = ComponentViewType(
            id = RiichiTileComponentViews.RED_DORA.id,
            valueClass = Unit::class,
            copyValue = {},
        )
        assertFailsWith<IllegalArgumentException> { registry.encode(ComponentViewSet.EMPTY.with(mismatched, Unit)) }
        assertFailsWith<IllegalArgumentException> { registry.decode(saved.map { it.copy(typeKey = RiichiTableComponentViews.POT_POINTS.id) }) }
    }

    /** 凍結後不可新增，同一身分也不可在凍結前重複登記。 */
    @Test
    fun `registration rejects duplicates and changes after freezing`() {
        val mutable = ComponentViewPersistenceRegistry()
        mutable.register(redDefinition())
        assertFailsWith<IllegalArgumentException> { mutable.register(redDefinition()) }
        mutable.freeze()
        assertFailsWith<IllegalStateException> { mutable.register(redDefinition()) }
    }

    /** 投影保存資料各自記錄登記的版本：舊版與沒有版本的紀錄先升級，較新版本被拒絕並指出投影 ID。 */
    @Test
    fun `view payloads carry and upgrade their own version`() {
        val trace = mutableListOf<Int>()
        val registry = ComponentViewPersistenceRegistry().apply {
            register(redDefinition())
            register(
                definition = ComponentViewPersistenceDefinition(
                    viewType = RiichiTableComponentViews.POT_POINTS,
                    serializer = ComponentIntPersistenceDto.serializer(),
                    toDto = ::ComponentIntPersistenceDto,
                    toDomain = { it.value },
                    versioning = PersistenceDtoVersioning.of(currentVersion = 3) {
                        step(fromVersion = 1) { payload -> JsonObject(payload - "points" + ("amount" to payload.getValue("points"))).also { trace += 1 } }
                        step(fromVersion = 2) { payload -> JsonObject(payload - "amount" + ("value" to payload.getValue("amount"))).also { trace += 2 } }
                    },
                ),
            )
        }
        val views = ComponentViewSet.EMPTY
            .with(RiichiTableComponentViews.POT_POINTS, 2000)
            .with(RiichiTileComponentViews.RED_DORA, Unit)
        val saved = registry.encode(views)
        val red = saved.single { it.typeKey == RiichiTileComponentViews.RED_DORA.id }
        val pot = saved.single { it.typeKey == RiichiTableComponentViews.POT_POINTS.id }
        val olderPot = TypedPersistenceDto(typeKey = pot.typeKey, payload = JsonObject(mapOf("points" to JsonPrimitive(2000))))

        assertEquals(listOf(1, 3), listOf(red.typeVersion, pot.typeVersion))
        assertEquals(views, registry.decode(saved))
        assertEquals(emptyList(), trace)
        assertEquals(views, registry.decode(listOf(olderPot, red)))
        assertEquals(listOf(1, 2), trace)
        val newer = assertFailsWith<UnsupportedPersistenceSchemaVersionException> { registry.decode(listOf(pot.copy(typeVersion = 4), red)) }
        assertTrue(RiichiTableComponentViews.POT_POINTS.id in newer.formatName)
    }

    /** 目前版本大於 1 卻沒有升級步驟的投影不能登記；同一個投影之後仍可用完整的版本設定登記。 */
    @Test
    fun `a view without its steps is refused and can register again`() {
        val registry = ComponentViewPersistenceRegistry()
        fun potDefinition(versioning: PersistenceDtoVersioning) = ComponentViewPersistenceDefinition(
            viewType = RiichiTableComponentViews.POT_POINTS,
            serializer = ComponentIntPersistenceDto.serializer(),
            toDto = ::ComponentIntPersistenceDto,
            toDomain = { it.value },
            versioning = versioning,
        )

        assertFailsWith<MissingPersistenceMigrationException> { registry.register(potDefinition(PersistenceDtoVersioning.of(currentVersion = 2) {})) }
        registry.register(potDefinition(PersistenceDtoVersioning.of(currentVersion = 2) { step(fromVersion = 1) { it } }))

        assertEquals(2, registry.encode(ComponentViewSet.EMPTY.with(RiichiTableComponentViews.POT_POINTS, 2000)).single().typeVersion)
    }

    /** 建立供牌面及整數投影保存使用的登記。 */
    private fun registry(): ComponentViewPersistenceRegistry = ComponentViewPersistenceRegistry().apply {
        register(redDefinition())
        register(
            definition = ComponentViewPersistenceDefinition(
                viewType = RiichiTableComponentViews.POT_POINTS,
                serializer = ComponentIntPersistenceDto.serializer(),
                toDto = ::ComponentIntPersistenceDto,
                toDomain = { it.value },
            ),
        )
        freeze()
    }

    /** 建立赤寶牌已公開特徵的保存轉換。 */
    private fun redDefinition(): ComponentViewPersistenceDefinition<Unit, ComponentUnitPersistenceDto> = ComponentViewPersistenceDefinition(
        viewType = RiichiTileComponentViews.RED_DORA,
        serializer = ComponentUnitPersistenceDto.serializer(),
        toDto = { ComponentUnitPersistenceDto },
        toDomain = {},
    )
}
