package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.CenterReservation
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 開局各項目（座位、牌牆、擲骰、發牌）共用的開局控制取得與確認，以及開局結束時要履行的桌中央預約與骰子清除。
 *
 * @property openingControls 各場地開局的座位、牌牆、擲骰、發牌之間的依賴與共用資料。
 * @property ownership 呈現工作的場次歸屬，確認場地仍是這一場這個開局世代。
 * @property tablePropPresenter 規則桌面物件的桌中央預約與釋放。
 * @property restoreDebts 桌中央預約移除物件後欠重擺的桌子。
 * @property tableProps 釋放預約之後重擺規則的桌上物件。
 * @property activeDiceRolls 仍有效的投擲，清除骰子時改為無效。
 * @property diceRollPresenter 移除已載入的骰子與結果舞台。
 */
class OpeningLifecycle(
    private val openingControls: OpeningControls,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val tablePropPresenter: TablePropPresenter,
    private val restoreDebts: TablePropRestoreDebts,
    private val tableProps: TablePropRestoration,
    private val activeDiceRolls: ActiveDiceRolls,
    private val diceRollPresenter: MahjongDiceRollPresenter,
) {
    /** 略過較晚送達的舊開局項目的診斷記錄。 */
    private val logger = mahjongCraftLogger(OpeningLifecycle::class)

    /**
     * 開局第一個項目（座位或牌牆）取得開局控制。開局已不是場地權威狀態中的開局、又沒有同一個開局的控制時不加入，
     * 所以較晚才送達的舊開局不會取代較新的開局。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 開局的局。
     * @return 開局控制。不加入時為 null。
     */
    internal fun install(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int): OpeningControl? {
        val control = openingControls.joinOrInstall(gameId, matchId, openingGeneration, roundSerial) {
            ownership.ownedGame(gameId, matchId, openingGeneration)?.tableState?.roundSerial == roundSerial
        }
        if (control == null) {
            logger.debug("Skipped a late opening item of a replaced opening: gameId={} generation={} roundSerial={}", gameId, openingGeneration, roundSerial)
        }
        return control
    }

    /**
     * 開局項目在掛起後恢復時是否可以繼續：場地仍是這一場這個開局世代的這一局，且控制仍是場地目前的開局。
     *
     * @param control 開局控制。
     * @return 可以繼續時為 true。
     */
    internal fun mayContinue(control: OpeningControl): Boolean = ownedOpening(control) != null

    /**
     * 場地目前的對局，只在仍是 [control] 這個開局（場次、開局世代與局都相同）、且控制沒有被取代或失效時採用。
     *
     * @param control 開局控制。
     * @return 確認過的對局。不符時為 null。
     */
    internal fun ownedOpening(control: OpeningControl): Game? = ownership.ownedGame(control.venueId, control.matchId, control.openingGeneration)
        ?.takeIf { it.tableState.roundSerial == control.roundSerial && openingControls.isCurrent(control) }

    /**
     * 在效果區段內確認仍是 [control] 這個開局（見 [ownedOpening]），再以確認時取得的對局執行 [block]。
     *
     * @param context 開局項目的佇列環境。
     * @param control 開局控制。
     * @param block 不掛起的寫入，收到確認過的對局。
     * @return 已執行時為 true。佇列已不允許寫入或已不是這個開局時為 false。
     */
    internal fun ownedEffect(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        block: (Game) -> Unit,
    ): Boolean {
        var game: Game? = null
        return context.effect(condition = { ownedOpening(control)?.also { game = it } != null }) { block(checkNotNull(game)) }
    }

    /**
     * 釋放 [control] 這個開局的桌中央預約的義務，依序兩個步驟、各自隔離失敗：
     *
     * - 清除這個開局的骰子，見 [clearDice]。排在釋放之前，所以重擺出的桌中央物件不會與這個開局的骰子同時出現。
     * - 釋放預約；確實釋放時依場地目前的對局重擺桌上物件，見 [CenterReservationRelease]。
     *
     * @param control 開局控制。
     * @param server 建立義務的項目擷取的伺服器，重擺使用。
     * @return 義務。
     */
    internal fun centerReservation(control: OpeningControl, server: MinecraftServer): RetirementObligation {
        val gameId = control.venueId
        val controlId = control.controlId
        val center = centerReservationOf(control)
        val step = CenterReservationRelease(
            // 釋放的是這一場最後一份生效中的預約時先標成待重擺，下面的重擺被中斷時由之後的 tick 補畫。
            release = { tablePropPresenter.releaseCenter(center).also { last -> if (last) restoreDebts.markRepaintDue(gameId, control.matchId) } },
            repaint = { tableProps.repaintOwned(server, gameId, control.matchId, "centerReservation", scheduleRetry = true) },
        )
        return RetirementObligation(
            name = "center reservation $controlId",
            matchId = control.matchId,
            steps = listOf(
                "clear the opening dice" to { clearDice(control) },
                "release the center reservation" to step::run,
            ),
        )
    }

    /**
     * 只清除 [control] 這個開局骰子的資源，讓沒有桌中央預約的開局也會清除骰子。擲骰項目第一次記錄投擲時發布。
     *
     * @param control 開局控制。
     * @return 資源。
     */
    internal fun diceResource(control: OpeningControl): RetirementObligation = RetirementObligation(
        name = "opening dice ${control.controlId}",
        matchId = control.matchId,
        steps = listOf(element = "clear the opening dice" to { clearDice(control) }),
    )

    /**
     * 清除 [control] 記下的每一次投擲：先把投擲改為無效，再以識別碼移除已載入的骰子與結果舞台，與位置索引無關。
     *
     * - 沒有載入的實體之後載入時因投擲已無效而在顯示之前移除。
     * - 可重試：只作用於同一批識別碼，不會碰到之後開局的骰子。
     *
     * @param control 開局控制。
     */
    internal fun clearDice(control: OpeningControl) {
        val rolled = openingControls.rolledDice(control)
        rolled.forEach { roll -> activeDiceRolls.invalidate(roll.rollKey) }
        rolled.forEach { roll -> diceRollPresenter.discard(roll.location, roll.entityIds) }
    }

    /**
     * [control] 這個開局的桌中央預約。一個開局控制最多一份預約，所以沿用在 session 內唯一的控制識別碼。
     *
     * @param control 開局控制。
     * @return 預約。
     */
    internal fun centerReservationOf(control: OpeningControl): CenterReservation = CenterReservation(control.venueId, control.matchId, control.controlId)
}
