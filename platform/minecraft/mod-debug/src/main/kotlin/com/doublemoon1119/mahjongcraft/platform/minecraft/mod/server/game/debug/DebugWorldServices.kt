package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ChangeAiStrategyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigUseCase
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.AiDecisionTimeoutOverrides
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.animation.DebugAnimationCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.DebugHumanCommandLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character.DebugSeatedParticipantCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision.DebugDecisionCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.DebugHistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.HistoryGenerationController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDealOccupantProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimerHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttempts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugEntitySpawnFault
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugFastCountdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugRemovedMatchClears
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugReturnToRoomGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTablePresentationGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugWinPresentationProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugProgressionCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugRoundCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomWatchCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.DebugStressCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.StressTestController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text.DebugTextCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeAttachmentKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinShowcaseOverride
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter

/**
 * 開發工具在一個存檔中使用的伺服器端服務，附加在 [WorldRuntime] 上。
 *
 * 每次開啟存檔時在這次存檔的容器中建立一組，以 [KEY] 附加；debug 指令執行時從這裡取得各子指令的處理物件。
 *
 * @property historyGeneration 隔離的牌譜生成。
 * @property scenario `scenario` 子指令的處理。
 * @property animation 自由 entity 動畫子指令的處理。
 * @property presentation 演出預覽子指令的處理。
 * @property text 訊息排版預覽子指令的處理。
 * @property decision 玩家決策互動預覽子指令的處理。
 * @property progression 終局推進預覽子指令的處理。
 * @property round 換局推進子指令的處理。
 * @property room 指定座位開局子指令的處理。
 * @property roomWatch 由機器人代打、讓呼叫者旁觀的子指令的處理。
 * @property history 隔離歷史生成子指令的處理。
 * @property stress 壓力測試子指令的處理。
 * @property seatedParticipant 已入座外部角色驗證情境的處理。
 * @property stressController 壓力測試的 tick 推進與停止時的清理。
 * @property entityLifecycle 臨時 entity 的到期清除。
 * @property presentationGate 讓自動測試暫停與放行指定場地的呈現工作。
 * @property spawnFault 讓自動測試使指定牌桌的實體生成失敗。
 * @property dealOccupant 讓自動測試在沒有實體牌牆的發牌生成牌之前佔用它的 UUID。
 * @property returnGate 讓自動測試在對局自然結束、回到房間之前停下。
 * @property humanCommands 讓自動測試讀取一場對局中被採用的真人命令與它們的來源。
 * @property aiDecisionTimeouts 讓自動測試換掉一局的 AI 決策等待上限。
 * @property removedMatchClears 讓自動測試確認被移除的對局確實執行了清除。
 * @property winPresentationProbe 讓自動測試在和牌演出步驟注入失敗並讀取觀察結果。
 * @property drawAttempts 讓自動測試把一次流局演出的觀察與故障綁定到它等待的那一次。
 * @property decisionTimerHold 讓自動測試停住指定場地的決策計時。
 * @property decisionTimeoutHold 讓自動測試擋住指定場地的逾時認領，計時與提示照常。
 * @property fastCountdown 讓自動測試宣告指定場地中哪些決策的倒數可以跟著伺服器加速。
 * @property resultMarkers 讓自動測試在一段結果封包都已排出之後收到標記。
 * @property decisionAvailability 讓自動測試在停住決策計時之後校正一次場地的計時。
 * @property tableTickRecorder 讓自動測試讀取伺服器每一刻記下的牌桌演出變化。
 * @property gameAbort 讓自動測試中止對局。
 * @property matchAbort 讓自動測試以場次中止對局，見 [AbortGameUseCase.abortMatch]。
 * @property tablePropPresenter 讓自動測試查詢桌中央的預約。
 * @property tablePropRestoreDebts 讓自動測試查詢桌上物件還沒重擺的牌桌。
 * @property resultDelivery 讓自動測試查詢伺服器已收下的局結算。
 * @property gameFlowCoordinator 讓自動測試在伺服器端送出命令與執行恢復流程。
 * @property winShowcaseOverride 讓自動測試指定下一次和牌的展示理由。
 * @property tableStateDelivery 讓自動測試確認牌桌狀態的送出來源沒有換掉。
 * @property updateRoomConfig 讓自動測試把指定場地的房間設定改回去，不經玩家目前所在的房間解析。
 * @property changeAiStrategy 讓自動測試以房主身分更換指定場地房間中 AI 的策略，不經玩家目前所在的房間解析。
 * @property configPresentations 讓自動測試以與房間畫面相同的審查準備房間設定。
 * @property moduleRegistry 讓自動測試以與房間畫面相同的審查準備房間設定。
 * @property gameplayAdmission 讓自動測試在伺服器端送出命令與執行恢復流程時，等到准許遊戲推進，見 [runAdmitted]。
 * @property handOrderLogs 讓自動測試確認用戶端已收到伺服器送出的每一個手牌排列項目。
 */
internal class DebugWorldServices(
    val historyGeneration: HistoryGenerationController,
    val scenario: DebugScenarioCommand,
    val animation: DebugAnimationCommand,
    val presentation: DebugPresentationCommand,
    val text: DebugTextCommand,
    val decision: DebugDecisionCommand,
    val progression: DebugProgressionCommand,
    val round: DebugRoundCommand,
    val room: DebugRoomCommand,
    val roomWatch: DebugRoomWatchCommand,
    val history: DebugHistoryCommand,
    val stress: DebugStressCommand,
    val seatedParticipant: DebugSeatedParticipantCommand,
    val stressController: StressTestController,
    val entityLifecycle: DebugPreviewEntityLifecycle,
    val presentationGate: DebugTablePresentationGate,
    val spawnFault: DebugEntitySpawnFault,
    val dealOccupant: DebugDealOccupantProbe,
    val returnGate: DebugReturnToRoomGate,
    val humanCommands: DebugHumanCommandLog,
    val aiDecisionTimeouts: AiDecisionTimeoutOverrides,
    val removedMatchClears: DebugRemovedMatchClears,
    val winPresentationProbe: DebugWinPresentationProbe,
    val drawAttempts: DebugDrawAttempts,
    val decisionTimerHold: DebugDecisionTimerHold,
    val decisionTimeoutHold: DebugDecisionTimeoutHold,
    val fastCountdown: DebugFastCountdown,
    val resultMarkers: DebugResultMarkers,
    val decisionAvailability: GameDecisionAvailabilityService,
    val tableTickRecorder: DebugTableTickRecorder,
    val gameAbort: GameAbortHandler,
    val matchAbort: AbortGameUseCase,
    val tablePropPresenter: TablePropPresenter,
    val tablePropRestoreDebts: TablePropRestoreDebts,
    val resultDelivery: ObserverResultDelivery,
    val gameFlowCoordinator: GameFlowCoordinator,
    val winShowcaseOverride: DebugWinShowcaseOverride,
    val tableStateDelivery: TableStateDelivery,
    val updateRoomConfig: UpdateConfigUseCase,
    val changeAiStrategy: ChangeAiStrategyUseCase,
    val configPresentations: GameConfigPresentationRegistry,
    val moduleRegistry: MahjongModuleRegistry,
    val gameplayAdmission: GameplayAdmission,
    val handOrderLogs: HandOrderLogs,
) {
    /** 附加在 [WorldRuntime] 上的鍵。 */
    companion object {
        /** 開發工具服務組的鍵。 */
        val KEY: WorldRuntimeAttachmentKey<DebugWorldServices> = WorldRuntimeAttachmentKey("mahjongcraft:debug")
    }
}
