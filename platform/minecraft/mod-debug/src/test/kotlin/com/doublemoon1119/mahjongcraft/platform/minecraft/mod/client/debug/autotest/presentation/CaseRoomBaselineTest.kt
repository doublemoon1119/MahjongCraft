package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.createRiichiScenarioContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [CaseRoomBaseline] 只讓案例在它開始時那一間房、而且只在自己的場次回到房間之後開局與換回設定。 */
class CaseRoomBaselineTest {
    private val game = createRiichiScenarioContext().currentGame

    /** 案例開始時的房間。 */
    private val entry = Room(
        id = game.id,
        hostId = game.hostId,
        gameConfig = GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig),
        lastMatchId = Uuid.random(),
    )

    private val baseline = checkNotNull(CaseRoomBaseline.of(entry, entry.gameConfig))

    /** 與案例開始時不同的設定。 */
    private val otherConfig = entry.gameConfig.copy(
        flowConfig = entry.gameConfig.flowConfig.copy(
            spectatingPolicy = SpectatingPolicy.entries.first { it != entry.gameConfig.flowConfig.spectatingPolicy },
        ),
    )

    /** 案例自己的場次。 */
    private val owned = Uuid.random()

    /** 案例的場次回到房間時帶回的設定：案例自己的場次帶回 [otherConfig]。 */
    private val returns = mapOf(owned to otherConfig)

    /** 沒變的房間可以開局，收拾時不必換回設定。 */
    @Test
    fun `the entry room allows a start and is untouched`() {
        assertTrue(baseline.isUntouched(entry))
        assertTrue(baseline.allowsStart(entry, returns))
        assertFalse(baseline.cameBackFromCase(entry, returns))
    }

    /** 案例自己的場次回到同一間房（設定換成那一場的）時可以再開一場，收拾時換回設定。 */
    @Test
    fun `a return from an owned match allows a start and a restore`() {
        val returned = entry.copy(lastMatchId = owned, gameConfig = otherConfig)

        assertFalse(baseline.isUntouched(returned))
        assertTrue(baseline.allowsStart(returned, returns))
        assertTrue(baseline.cameBackFromCase(returned, returns))
    }

    /** 案例的場次回到房間之後有人改了設定時不開局，也不換回設定，避免蓋掉別人的變更。 */
    @Test
    fun `settings changed after an owned return allow nothing`() {
        val edited = entry.copy(lastMatchId = owned, gameConfig = entry.gameConfig)

        assertFalse(baseline.allowsStart(edited, returns))
        assertFalse(baseline.cameBackFromCase(edited, returns))
    }

    /** 案例開始時房間的設定與步驟開始時記下的不同（中間有人改過）時沒有基準，案例不開始。 */
    @Test
    fun `an entry room with settings other than the step's has no baseline`() {
        assertNull(CaseRoomBaseline.of(entry, otherConfig))
    }

    /** 對局帶回的設定由對局的規則設定與流程設定組成，與房間開局時的設定相同。 */
    @Test
    fun `a match returns its rule and flow settings`() {
        assertEquals(GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig), CaseRoomBaseline.returnConfig(game))
    }

    /** 別人的場次回到同一間房時不開局，也不換回設定。 */
    @Test
    fun `a return from another match allows nothing`() {
        val returned = entry.copy(lastMatchId = Uuid.random())

        assertFalse(baseline.allowsStart(returned, returns))
        assertFalse(baseline.cameBackFromCase(returned, returns))
    }

    /** 房間解散後重開（實例不同）時，即使上一場是案例的場次也不開局、不換回設定。 */
    @Test
    fun `a replaced room allows nothing`() {
        val replaced = entry.copy(admission = entry.admission.copy(instanceId = Uuid.random()))

        assertFalse(baseline.allowsStart(replaced, returns))
        assertFalse(baseline.allowsStart(replaced.copy(lastMatchId = owned, gameConfig = otherConfig), returns))
        assertFalse(baseline.cameBackFromCase(replaced.copy(lastMatchId = owned, gameConfig = otherConfig), returns))
    }

    /** 沒有場次回到房間但設定變了時不開局，避免收拾時把案例開始時的設定蓋掉別人改的設定。 */
    @Test
    fun `changed settings without a return allow nothing`() {
        val changed = entry.copy(gameConfig = otherConfig)

        assertFalse(baseline.isUntouched(changed))
        assertFalse(baseline.allowsStart(changed, returns))
    }

    /** 沒有房間時什麼都不允許。 */
    @Test
    fun `no room allows nothing`() {
        assertFalse(baseline.isUntouched(null))
        assertFalse(baseline.allowsStart(null, returns))
        assertFalse(baseline.cameBackFromCase(null, returns))
    }
}
