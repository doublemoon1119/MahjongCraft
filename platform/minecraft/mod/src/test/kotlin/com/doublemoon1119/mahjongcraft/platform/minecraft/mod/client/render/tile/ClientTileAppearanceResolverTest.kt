package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.MinecraftRuleTileAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.applyGameView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.applyView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.bundledClientRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證 client 牌組外觀只依公開規則解析，並在桌況與 session 生命週期變動時正確更新。 */
class ClientTileAppearanceResolverTest {
    /** 登記內建規則的網路轉換集合。 */
    private val registries: NetworkDtoRegistries = bundledClientRegistries()

    /** 驗證兩張桌子的牌組外觀快取互不覆蓋。 */
    @Test
    fun `appearance cache is isolated per table`() {
        val (resolver, store) = fixture()
        val firstTable = Uuid.random()
        val secondTable = Uuid.random()

        store.applyGameView(snapshot(firstTable, RiichiRuleConfig()), revision = 1L, registries = registries, config = GameConfig(RiichiRuleConfig()))
        store.applyGameView(snapshot(secondTable, TaiwanRuleConfig()), revision = 1L, registries = registries, config = GameConfig(TaiwanRuleConfig()))

        assertEquals(RIICHI_APPEARANCE, resolver.resolve(firstTable).id)
        assertEquals(TAIWAN_APPEARANCE, resolver.resolve(secondTable).id)
        assertEquals(RIICHI_APPEARANCE, resolver.resolve(firstTable).id)
    }

    /** 清除單一桌子的外觀快取時，不得影響其他桌子的外觀。 */
    @Test
    fun `clear table keeps another table appearance`() {
        val (resolver, store) = fixture()
        val firstTable = Uuid.random()
        val secondTable = Uuid.random()
        store.applyGameView(snapshot(firstTable, RiichiRuleConfig()), revision = 1L, registries = registries, config = GameConfig(RiichiRuleConfig()))
        store.applyGameView(snapshot(secondTable, TaiwanRuleConfig()), revision = 1L, registries = registries, config = GameConfig(TaiwanRuleConfig()))

        assertEquals(RIICHI_APPEARANCE, resolver.resolve(firstTable).id)
        assertEquals(TAIWAN_APPEARANCE, resolver.resolve(secondTable).id)
        store.removeTable(firstTable)
        store.applyVacantView(secondTable)
        resolver.clear(firstTable)

        assertEquals(DEFAULT_APPEARANCE, resolver.resolve(firstTable).id)
        assertEquals(TAIWAN_APPEARANCE, resolver.resolve(secondTable).id)
    }

    /** 驗證對局內容清掉後，正在展示的舊桌面仍使用原本的牌組外觀。 */
    @Test
    fun `leaving the game keeps appearance for an active presentation`() {
        val (resolver, store) = fixture()
        val tableId = Uuid.random()
        store.applyGameView(snapshot(tableId, RiichiRuleConfig()), revision = 1L, registries = registries, config = GameConfig(RiichiRuleConfig()))
        assertEquals(RIICHI_APPEARANCE, resolver.resolve(tableId).id)

        store.applyVacantView(tableId)

        assertEquals(RIICHI_APPEARANCE, resolver.resolve(tableId).id)
    }

    /** 驗證同一桌換成另一套規則後，新的公開快照會覆蓋舊牌組外觀。 */
    @Test
    fun `a new game on the same table replaces the cached appearance`() {
        val (resolver, store) = fixture()
        val tableId = Uuid.random()
        store.applyGameView(snapshot(tableId, RiichiRuleConfig()), revision = 1L, registries = registries, config = GameConfig(RiichiRuleConfig()))
        assertEquals(RIICHI_APPEARANCE, resolver.resolve(tableId).id)

        store.applyGameView(snapshot(tableId, TaiwanRuleConfig()), revision = 1L, registries = registries, config = GameConfig(TaiwanRuleConfig()))

        assertEquals(TAIWAN_APPEARANCE, resolver.resolve(tableId).id)
    }

    /** 驗證 session 清理會丟棄舊桌快取，避免新世界沿用舊牌組外觀。 */
    @Test
    fun `session clear removes cached appearance`() {
        val (resolver, store) = fixture()
        val tableId = Uuid.random()
        store.applyGameView(snapshot(tableId, RiichiRuleConfig()), revision = 1L, registries = registries, config = GameConfig(RiichiRuleConfig()))
        assertEquals(RIICHI_APPEARANCE, resolver.resolve(tableId).id)

        resolver.clear()
        store.applyVacantView(tableId)

        assertEquals(DEFAULT_APPEARANCE, resolver.resolve(tableId).id)
    }

    /** 驗證解析器只看公開規則設定，不會因為公開或隱藏牌種不同而改變牌組外觀。 */
    @Test
    fun `hidden tile identity cannot influence appearance selection`() {
        val (resolver, store) = fixture()
        val tableId = Uuid.random()
        val publicSnapshot = snapshot(tableId, RiichiRuleConfig())

        store.applyGameView(publicSnapshot, revision = 1L, registries = registries)
        val first = resolver.resolve(tableId)
        store.applyGameView(
            snapshot = publicSnapshot.copy(publicTileIds = setOf(Uuid.random())),
            revision = 2L,
            registries = registries,
        )

        assertEquals(first, resolver.resolve(tableId))
        assertEquals(RIICHI_APPEARANCE, first.id)
    }

    /**
     * 送出空桌視圖，清掉該桌的房間與對局內容。
     *
     * @param tableId 桌子。
     */
    private fun ClientMahjongStateStore.applyVacantView(tableId: Uuid) {
        applyView(tableId, ObserverBaseDto.Vacant)
    }

    /** 建立不依賴 Minecraft client 的 resolver 測試 fixture。 */
    private fun fixture(): Pair<ClientTileAppearanceResolver, ClientMahjongStateStore> {
        val store = ClientMahjongStateStore(registries)
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val assets = MinecraftTileAssetRegistryImpl().apply {
            register(riichiAppearance())
            register(taiwanAppearance())
            register(MinecraftRuleTileAppearanceDefinition(RiichiRuleModuleIds.RIICHI, RIICHI_APPEARANCE))
            register(MinecraftRuleTileAppearanceDefinition(TaiwanRuleModuleIds.TAIWAN, TAIWAN_APPEARANCE))
        }
        return ClientTileAppearanceResolver(store, modules, assets) to store
    }

    /** 建立指定規則的公開桌況快照。 */
    private fun snapshot(
        tableId: Uuid,
        config: MahjongRuleConfig,
    ): TableStateSnapshot = when (config) {
        is RiichiRuleConfig -> FakeRiichiTableStateFactory.create(
            id = tableId,
            players = listOf(FakeMahjongPlayerFactory.create()),
            config = config,
        ).toSnapshot(visibleHandPlayerIds = emptySet())
        is TaiwanRuleConfig -> FakeRiichiTableStateFactory.create(
            id = tableId,
            players = listOf(FakeMahjongPlayerFactory.create()),
            config = config,
        ).toSnapshot(visibleHandPlayerIds = emptySet())
        else -> error("Unsupported test config")
    }

    /** 建立測試用四人日麻牌組外觀。 */
    private fun riichiAppearance() = MinecraftTileSetAppearanceDefinition(
        id = RIICHI_APPEARANCE,
        coverTextureId = "example:tile/cover",
        unknownFaceTextureId = "example:tile/hidden",
    )

    /** 建立測試用台灣麻將牌組外觀。 */
    private fun taiwanAppearance() = MinecraftTileSetAppearanceDefinition(
        id = TAIWAN_APPEARANCE,
        coverTextureId = "example:tile/cover_taiwan",
        unknownFaceTextureId = "example:tile/hidden_taiwan",
    )

    private companion object {
        const val RIICHI_APPEARANCE = "example:riichi_tiles"
        const val TAIWAN_APPEARANCE = "example:taiwan_tiles"
        const val DEFAULT_APPEARANCE = "mahjongcraft:default"
    }
}
