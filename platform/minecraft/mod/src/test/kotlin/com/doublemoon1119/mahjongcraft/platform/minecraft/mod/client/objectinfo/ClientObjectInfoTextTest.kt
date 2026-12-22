package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftObjectInfoKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistryImpl
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** 驗證準星指到麻將物件時的文字，以及哪些牌面可以顯示名稱。 */
class ClientObjectInfoTextTest {
    private val text = ClientObjectInfoText(
        ruleNames = RuleModuleDisplayNameRegistryImpl(),
        strategyNames = AiStrategyDisplayNameRegistryImpl(),
        tileNames = TileDisplayNameRegistryImpl(),
        roundInfoLineDisplayRegistry = RoundInfoLineDisplayRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE),
        tileAssetRegistry = MinecraftTileAssetRegistryImpl(),
        tileEmojiRegistry = TileEmojiRegistryImpl(),
    )

    /** 等待中的房間顯示規則、人數與狀態。 */
    @Test
    fun `a waiting room shows its rule players and state`() {
        val lines = text.table(TableObjectInfo.Waiting(ruleModuleId = "example:rule", playerCount = 1, maximumPlayerCount = 4))

        assertEquals(listOf(MinecraftRoomScreenKeys.LOBBY_SUMMARY, MinecraftRoomScreenKeys.LOBBY_WAITING), lines.map(::key))
        assertEquals(listOf("example:rule", "1", "4"), arguments(lines.first()))
    }

    /** 對局中依序顯示規則、狀態與全部局況行。 */
    @Test
    fun `a running game shows its rule state and every round line`() {
        val lines = text.table(playing(roundLines = listOf(RoundInfoLine("example:first"), RoundInfoLine("example:second"))))

        assertEquals(listOf(MinecraftRoomScreenKeys.LOBBY_SUMMARY, MinecraftObjectInfoKeys.TABLE_PLAYING), lines.take(2).map(::key))
        assertEquals(listOf("example:first", "example:second"), lines.drop(2).map(Component::getString))
    }

    /** 真人都離線時以暫停取代對局中。 */
    @Test
    fun `a paused game says so`() {
        val lines = text.table(playing(offlinePaused = true))

        assertEquals(listOf(MinecraftRoomScreenKeys.LOBBY_SUMMARY, MinecraftMessageKeys.ROUND_INFO_OFFLINE_PAUSED), lines.map(::key))
    }

    /** 還沒收到對局時不猜測規則。 */
    @Test
    fun `a game the client has not received shows only its state`() {
        val lines = text.table(playing(ruleModuleId = null))

        assertEquals(listOf(MinecraftObjectInfoKeys.TABLE_PLAYING), lines.map(::key))
    }

    /** 蓋著、正在翻面、隱形或不知道牌面的牌不顯示名稱。 */
    @Test
    fun `only a face that can be seen has a name`() {
        val face = TileFaceView(Tile.Honor.East)

        assertEquals(face, ClientObjectInfoText.visibleTileFace(face = face, pose = MahjongTilePose.STANDING, turning = false, invisible = false))
        assertEquals(face, ClientObjectInfoText.visibleTileFace(face = face, pose = MahjongTilePose.FACE_UP, turning = false, invisible = false))
        assertNull(ClientObjectInfoText.visibleTileFace(face = face, pose = MahjongTilePose.FACE_DOWN, turning = false, invisible = false))
        assertNull(ClientObjectInfoText.visibleTileFace(face = face, pose = MahjongTilePose.STANDING, turning = true, invisible = false))
        assertNull(ClientObjectInfoText.visibleTileFace(face = face, pose = MahjongTilePose.STANDING, turning = false, invisible = true))
        assertNull(ClientObjectInfoText.visibleTileFace(face = null, pose = MahjongTilePose.STANDING, turning = false, invisible = false))
    }

    /** 建立對局中的桌況。 */
    private fun playing(
        ruleModuleId: String? = "example:rule",
        roundLines: List<RoundInfoLine> = emptyList(),
        offlinePaused: Boolean = false,
    ): TableObjectInfo.Playing = TableObjectInfo.Playing(
        ruleModuleId = ruleModuleId,
        playerCount = 4,
        roundLines = roundLines,
        offlinePaused = offlinePaused,
    )

    /** 讀取翻譯 key。 */
    private fun key(component: Component): String = assertIs<TranslatableContents>(component.contents).key

    /** 讀取翻譯參數的文字。 */
    private fun arguments(component: Component): List<String> = assertIs<TranslatableContents>(component.contents).args.map { (it as? Component)?.string ?: it.toString() }
}
