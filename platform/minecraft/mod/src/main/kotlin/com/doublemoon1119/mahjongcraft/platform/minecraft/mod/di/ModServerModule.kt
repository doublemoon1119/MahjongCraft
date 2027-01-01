package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di

import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DefaultGameConfigProvider
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionPromptProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDeliveryListener
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewProjectionFailureListener
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshotCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.flowServerModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.minecraftServerModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventDeliveryReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventLocationSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldStopTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.HumanCommandObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.InitialDealProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.RemovedMatchClearListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ReturnToRoomHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationSettlementListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentationsLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusySourceRefresher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRollsLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.OfflineMatchPauseLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.SittingHeightRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.TableStatusSourceLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeExtensionRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.AchievementGrantGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.AchievementService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.AdvancementAchievementGrantGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.AdvancementStatisticsAchievementGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.StatisticsAchievementGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterBindings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterCapabilityRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiCharacterTracking
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiSeatPlacementService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.EntityMahjongSeatingPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.RoomParticipantRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.SeatedParticipantService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.WorldParticipantPresenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerLifecycleAppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerThreadCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.LoaderServerConfigPathProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigChangeService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigPathProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigRequestService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.EntityMahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.MahjongTileCollisionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.CommittedFactsDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.LoggingGameEventDeliveryReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.MinecraftTablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.RemovedMatchCleanup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ServerThreadGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePropRefreshScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TableBusySourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.SnapshotGameEventLocationSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningInitialDeal
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningWallPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.RoundAndPlayerInfoPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TimedPresentationWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TrackerGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftTablePresentationQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAdmissionHistory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ObserverResultPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ResultRetentionListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.SettlementPageAdvancer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.SettlementPanelPresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.WinPresentationSequence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.MatchSettlementReplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableSnapshotAdopter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableSnapshotPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.AutoDrawAutomatedAdvanceFollowUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.MahjongAutoDrawService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.InGameCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.MahjongTableGameActionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.AutomaticControlUpdateService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.DecisionTimerScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.GameActionCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.MinecraftObserverDecisionPromptProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.PlayerDecisionPromptFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.AuthoritativeStoreLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.ExhaustiveDrawSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.MatchSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationGameAbortEffects
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationShowcaseScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.LoggingAiDecisionReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.LoggingAutomatedAdvanceFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.LoggingGameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.LoggingWinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.LoggingAuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.StressTestHistorySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.retentionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.storageSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AiCharacterSnapshotDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AiCharacterSnapshotSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AutomaticControlResyncReplySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ObserverResultPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ObserverViewPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.PlayerIdentitySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification.GameConfigTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification.ImmediatePlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification.PlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ChunkTrackingObserverAudienceSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.LoggingObserverViewProjectionFailureListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MainThreadObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverViewReplicationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.TableAdoptionPersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.TableLocationPersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.PlayerConnectionLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerPresence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.BuiltInDefaultGameConfigProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongLobbyInfoLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongLobbyInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.ReachableMahjongTableResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomInvitationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomInvitationWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomMemberCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.ServerRoomInvitationWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.ServerSelectableRules
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.TableOccupancyReplies
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEventRouter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatPlacementRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatProviderRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatingSessionFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.StoolSeatServiceLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.LoggingPlayerStatisticsItemFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.MatchStatisticsService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.PlayerStatisticsQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.PlayerStatisticsTotalsService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin.RunningTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin.TableAdminCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin.TableDescriptions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.LoadedManagedEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCandidates
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.BroadcastTableRemovalNotifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.LocatedTablePresentationClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.ReplacedTableWorldCleanup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableCleanupQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableRemovalNotifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.WorldLocatedTablePresentationClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.ServerTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableBlockLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableLocationValidationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableSpaceCellScanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableSpaceObstructionScanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableSpaceObstructionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.WorldTableBlockLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.EntityMahjongPlayerInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.EntityMahjongRoundInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.EntityMahjongTileSelectionConfirmPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.EntityTableStatusPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.ServerTableStatusSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.EntityTablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropKindRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropKindRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.MatchSettlementReplays
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.EntityMahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.EntityMahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.ServerLoopTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.ServerWarmUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.OpenWorlds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldOpenCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationPreferences
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitations
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module
import org.koin.plugin.module.dsl.scoped
import org.koin.plugin.module.dsl.single

/**
 * Minecraft server 流程使用的定義，與載入器無關。
 *
 * Dedicated server 與 client 程序內的 integrated server 都需要此 module。它包含 [flowServerModule]、[minecraftServerModule]、
 * [modCommonModule]、[worldScopeModule] 與所有 server-side adapter，不包含 HUD、renderer 或其他 Minecraft client-only 類別。
 *
 * - 根層只放擴充登記、程序層的發布槽與事件路由、只保存查找的座位 provider；其餘伺服器端定義屬於每次開啟的存檔，寫在
 *   [WorldScope] 區塊。
 * - scope 區塊從 [WorldScopeSource] 取得這次開啟的伺服器與開啟時組成的胡牌後續判定。
 * - scope 區塊的定義在建構時取得依賴，之後不再向容器取物件。
 * [CoreExtensionRegistries] 與 [NativeExtensionRegistries] 把既有 registry 組成 bootstrap 註冊、診斷快照與凍結使用的集合，
 * 不建立第二份實例。
 */
val modServerModule = module {
    includes(flowServerModule, minecraftServerModule, modCommonModule, worldScopeModule)

    single<RoomParticipantRegistry>()
    single<AiCharacterCapabilityRegistry>()
    single<SeatPlacementRegistry>()
    single<SittingHeightRegistry>()
    single<CoreExtensionRegistries>()
    single<NativeExtensionRegistries>()

    single<WorldRuntimeHolder>() bind OpenWorlds::class
    single<WorldEventRouter>()
    // 程序常駐的座位 provider 只保存查找，每次解析時才以世界找出所屬存檔的乘坐服務。
    single<StoolSeatServiceLookup> {
        StoolSeatServiceLookup(get<WorldRuntimeHolder>().businessService { it.stoolSeatService })
    }
    single<ActiveTablePresentationsLookup> {
        ActiveTablePresentationsLookup(get<WorldRuntimeHolder>().businessService { it.activeTablePresentations })
    }
    single<ActiveDiceRollsLookup> {
        ActiveDiceRollsLookup(get<WorldRuntimeHolder>().businessService { it.activeDiceRolls })
    }
    single<OfflineMatchPauseLookup> {
        OfflineMatchPauseLookup(get<WorldRuntimeHolder>().businessService { it.offlineMatchPause })
    }
    single<TableStatusSourceLookup> {
        TableStatusSourceLookup(get<WorldRuntimeHolder>().businessService { it.tableStatusSource })
    }
    single<TableBusySourceRefresher> {
        val holder = get<WorldRuntimeHolder>()
        TableBusySourceRefresher { server, source -> holder.findOwnedBy(server)?.services?.presentationBusyTracker?.refreshSource(source) }
    }
    single<AuthoritativeStoreLookup> {
        val holder = get<WorldRuntimeHolder>()
        AuthoritativeStoreLookup { server -> holder.findOwnedBy(server)?.services?.authoritativeStore }
    }
    single<SeatProviderRegistryImpl>()
    single<MahjongStoolSeatProvider>() bind SeatProvider::class
    single<TablePropKindRegistryImpl>() bind TablePropKindRegistry::class
    single<HeadlessFlowRegistries>()
    // 每次遊戲執行只熱身一次，所以放在根層；預先載入從每次開啟存檔的伺服器服務出發。
    single<ServerWarmUp> {
        ServerWarmUp.create(registries = get(), failurePolicy = get(), loaderPlatform = get(), roots = listOf(WorldEntryServices::class.java))
    }
    // 根層的胡牌結算細節 registry 在擴充失敗時回報；只寫記錄，不保存存檔資料。
    single<LoggingWinSettlementDetailFailureReporter>() bind WinSettlementDetailFailureReporter::class
    single<LoggingPlayerStatisticsItemFailureReporter>() bind PlayerStatisticsItemFailureReporter::class
    single<PlayerStatisticsItemEvaluator>()

    scope<WorldScope> {
        scoped<MinecraftServer> { checkNotNull(getSource<WorldScopeSource>()).server }
        scoped<WinRoundContinuationResolution> { checkNotNull(getSource<WorldScopeSource>()).winRoundContinuation() }
        scoped<WorldReplyGate> { WorldReplyGate(source = checkNotNull(getSource<WorldScopeSource>()), holder = get(), dispatchers = get()) } bind WorldOpenCheck::class
        scoped<AiSeatPlacementService>()

        scoped<ServerHolder>()
        scoped<WorldEntryServices>()

        scoped<AdvancementAchievementGrantGateway>() bind AchievementGrantGateway::class
        scoped<AdvancementStatisticsAchievementGateway>() bind StatisticsAchievementGateway::class
        scoped<AchievementService>()

        scoped<ServerLifecycleAppCoroutineScope>() bind AppCoroutineScope::class
        scoped<ServerThreadCoroutineDispatchers>() bind CoroutineDispatchers::class
        scoped<SessionBackgroundScope>()

        scoped<LoaderServerConfigPathProvider>() bind ServerConfigPathProvider::class
        scoped<ServerConfigCommand>()
        scoped<ServerConfigManager>()
        scoped<ServerConfigChangeService>()
        scoped<ServerConfigRequestService>()

        scoped<EntityMahjongDiceRollPresenter>() bind MahjongDiceRollPresenter::class
        scoped {
            val store = get<AuthoritativeStateStore>()
            ActiveDiceRolls(currentMatch = { tableId -> store.state.value.games[tableId]?.matchId })
        }
        scoped {
            val store = get<AuthoritativeStateStore>()
            ActiveTablePresentations(currentMatch = { tableId -> store.state.value.games[tableId]?.matchId })
        }

        scoped<EntitySpawnGateway>()
        scoped<EntitySpawnRefusals>()
        scoped<MahjongTileCollisionService>()
        scoped<LoadedManagedEntities>()

        scoped<CommittedFactsDispatcher>()
        scoped<LoggingGameEventDeliveryReporter>() bind GameEventDeliveryReporter::class
        scoped<SnapshotGameEventLocationSource>() bind GameEventLocationSource::class
        scoped<TableSourceRegistry>() bind TableActivations::class
        scoped<TrackerGamePresentationBusyGate>() bind GamePresentationBusyGate::class
        scoped<RemovedMatchCleanup>()
        scoped<ServerThreadGamePresentationPublisher>() binds arrayOf(GamePresentationPublisher::class, TableSnapshotPresenter::class, TableSnapshotAdopter::class)
        scoped<GameEventExclusions>()
        scoped<ObserverResultPublication>()
        scoped<ResultRetentionListener>() bind ObserverResultDeliveryListener::class
        scoped<OpeningControls>()
        scoped<OpeningLifecycle>()
        scoped<OpeningDiceRolls>()
        scoped<OpeningWallPresentation>()
        scoped<OpeningInitialDeal>()
        scoped<TimedPresentationWork>()
        scoped<RoundAndPlayerInfoPresentation>()
        scoped<PresentedTables>()
        scoped<TablePropRestoreDebts>()
        scoped<TableContextResolver>()
        scoped<TableTileArranger>()
        scoped<TablePropRestoration>()
        scoped<TablePresentationBusyTracker>()
        scoped<TableBusySourceEvents>()
        scoped<StorePresentationMatchLookup>() bind PresentationMatchLookup::class
        scoped<TablePresentationOwnership<MinecraftPresentationServerThread>> {
            TablePresentationOwnership(
                queue = get<MinecraftTablePresentationQueue>(),
                matchLookup = get(),
                busyTracker = get(),
                holds = get(),
                settlementListeners = get(),
                activations = get(),
            )
        }
        scoped<MinecraftTablePresentationSessionState>() bind TablePresentationSessionState::class
        scoped<MinecraftTablePresentationQueue>() bind PresentationAdmissionHistory::class

        scoped<AutomaticControlUpdateService>()
        scoped<LoggingAiDecisionReporter>() bind AiDecisionReporter::class
        scoped<LoggingAutomatedAdvanceFailureReporter>() bind AutomatedAdvanceFailureReporter::class
        scoped<LoggingAuthoritativeStateFailureReporter>() bind AuthoritativeStateFailureReporter::class
        scoped<AutoDrawAutomatedAdvanceFollowUp>() bind AutomatedAdvanceFollowUp::class
        scoped<TablePresentationGameAbortEffects>() bind GameAbortEffects::class
        scoped<WorldLocatedTablePresentationClearer>() bind LocatedTablePresentationClearer::class
        scoped<LoggingGameFailureDiagnosticsReporter>() bind GameFailureDiagnosticsReporter::class
        scoped<DecisionTimerScheduler>()
        scoped<ExhaustiveDrawSettlementPresentationScheduler>()
        scoped<InGameCommand>()
        scoped<MatchSettlementPresentationScheduler>()
        scoped<WinCelebrationEffectScheduler>()
        scoped<WinCelebrationShowcaseScheduler>()
        scoped<WinSettlementPresentationScheduler>()
        scoped<WinPresentationSequence>()
        scoped<SettlementPanelPresentations>() bind MatchSettlementReplay::class
        scoped<SettlementPageAdvancer>()
        scoped<GameActionCandidateResolver>()
        scoped<MahjongAutoDrawService>()
        scoped<MahjongTableGameActionService>()
        // 保存服務經由還原與決策計時間接依賴操作提示，建構時取得它會形成循環；延後到組裝結束時取得，之後只用取得的那一個。
        scoped {
            val persistence = lazy { get<AuthoritativeStatePersistence>() }
            checkNotNull(getSource<WorldScopeSource>()).afterAssembly { persistence.value }
            ServerAiPlayerDisplayNameResolver { matchId ->
                persistence.value.characterSnapshot()?.characters?.matchPlayers(matchId).orEmpty()
            }
        }
        scoped<PlayerDecisionPromptFactory>()
        scoped<MinecraftObserverDecisionPromptProjector>() bind ObserverDecisionPromptProjector::class
        scoped<ReadinessAnalysisDtoMapper>()
        scoped<TableEndListeners>()
        scoped<TablePresentationHolds>()
        scoped<WinCelebrationRequestAdjusters>()
        scoped<WinPresentationProbes>()
        scoped<InitialDealProbes>()
        scoped<RemovedMatchClearListeners>()
        scoped<ReturnToRoomHolds>() bind ReturnToRoomHold::class
        scoped<HumanCommandObservers>() bind HumanCommandObserver::class
        scoped<TablePresentationSettlementListeners>()

        scoped<HistoryCommand>()
        scoped<RunningTables>()
        scoped<TableDescriptions>()
        scoped<TableAdminCommand>()
        // 量測用 observer 只在壓力測試另建的實例傳入，正式組裝不提供。最後寫入的上限取自這次存檔的停止時限。
        scoped {
            val persistence = get<AuthoritativeStatePersistence>()
            val configState = get<MinecraftServerConfigState>()
            val locations = get<TableLocationRegistry>()
            HistoryOutboxWriter(
                store = get(),
                registries = get(),
                dispatchers = get(),
                moduleRegistry = get(),
                venueDimension = { venueId -> locations.get(venueId)?.location?.dimensionId },
                presentationNotes = get(),
                settings = { configState.current.history.storageSettings() },
                retentionCoordinator = get(),
                log = Slf4jStorageLog,
                characterAppearance = { matchId, playerId -> persistence.characterSnapshot()?.characters?.matchPlayers(matchId)?.get(playerId)?.let(AiCharacterSnapshotCodec()::encode) },
                shutdownFlushTimeout = checkNotNull(getSource<WorldScopeSource>()).prepared(WorldStopTimings::class).historyFinalWrite,
            )
        }
        scoped<HistoryQueryService>()
        scoped {
            val exclusions = get<GameEventExclusions>()
            val configState = get<MinecraftServerConfigState>()
            MatchStatisticsService(
                moduleRegistry = get(),
                componentRegistry = get(),
                componentViews = get<PersistenceRegistries>().componentViews,
                evaluator = get(),
                isExcluded = exclusions::contains,
                isRecording = { configState.current.statistics.enabled },
                dispatchers = get(),
            )
        }
        scoped<PlayerStatisticsQueryService>()
        scoped {
            val configState = get<MinecraftServerConfigState>()
            PlayerStatisticsTotalsService(
                statistics = get(),
                scope = get<SessionBackgroundScope>(),
                dispatchers = get(),
                achievements = get(),
                publish = get<CommittedFactsDispatcher>()::publishStatisticsUpdate,
                failurePolicy = get(),
                defaultVisibility = { configState.current.statistics.defaultVisibility },
            )
        }
        scoped { HistoryRetentionCoordinator(MinecraftHistoryConfig().retentionPolicy()) }
        scoped<StressTestHistorySource>()

        scoped<AutomaticControlResyncReplySender>()
        scoped<ObserverViewPacketSender>() bind ObserverViewSender::class
        scoped<PlayerIdentitySender>()
        scoped<ObserverResultPacketSender>() bind ObserverResultSender::class
        scoped { ResultNameDescriptors(get<AuthoritativeStatePersistence>()) }
        scoped<HandOrderLogs>()
        scoped<HandOrderDelivery>()

        scoped<GameConfigTextFormatter>()
        scoped<PlayerFeedbackPublisher>() binds arrayOf(MinecraftPlayerFeedbackPublisher::class, ImmediatePlayerFeedback::class)

        scoped<ChunkTrackingObserverAudienceSource>() bind ObserverAudienceSource::class
        scoped<ObserverViewReplicationService>()
        // 決策計時經由這個服務依賴同步服務，而同步服務經由封包傳送間接依賴保存與還原，建構時取得會形成循環；延後到組裝結束時取得。
        scoped<ObserverVenueSynchronizer> {
            val replicator = lazy { get<ObserverViewReplicator>() }
            checkNotNull(getSource<WorldScopeSource>()).afterAssembly { replicator.value }
            MainThreadObserverVenueSynchronizer(dispatchers = get(), replicator = replicator)
        }
        scoped<LoggingObserverViewProjectionFailureListener>() bind ObserverViewProjectionFailureListener::class
        scoped<ObserverConnectionRegistry>()
        scoped<TableInteractionHolders>()

        scoped<AuthoritativeStatePersistence>()
        scoped<MahjongDataStatus>()
        scoped<TableLocationPersistence>()
        scoped<TableAdoptionCandidates>()
        scoped { get<TablePresentationOwnership<MinecraftPresentationServerThread>>().outstanding }
        scoped {
            TableAdoptionCapture(
                sources = get(),
                candidates = get(),
                outstanding = get(),
                matchLookup = get(),
                presentedTables = get(),
                presentations = get(),
                tableStateCodec = get(),
                propRestoreDebts = get(),
            )
        }
        scoped<TableAdoptionPersistence>()
        scoped<TableAdoption>()

        scoped<PlayerConnectionLifecycleService>()
        scoped<ServerPlayerPresence>() bind PlayerPresence::class
        scoped<ServerPlayerIdentityStore>()

        scoped<BuiltInDefaultGameConfigProvider>() bind DefaultGameConfigProvider::class
        scoped<MahjongLobbyInfoLifecycleService>()
        scoped<MahjongLobbyInfoPresenter>()
        scoped<RoomCommand>()
        scoped<RoomConfigCommand>()
        scoped<ServerSelectableRules>()
        scoped<MahjongTableRoomService>()
        scoped<RoomInvitations>()
        scoped<RoomInvitationPreferences>()
        scoped<ServerRoomInvitationWorld>() bind RoomInvitationWorld::class
        scoped<RoomInvitationService>()
        scoped<TableOccupancyReplies>()
        scoped<ReachableMahjongTableResolver>()
        scoped<RoomMemberCandidateResolver>()

        scoped<AiCharacterSnapshotSender>() bind AiCharacterSnapshotDelivery::class
        scoped<AiCharacterTracking>()
        scoped<AiCharacterBindings>()
        scoped<SeatedParticipantService>()
        scoped<AiCharacterManager>()
        scoped<WorldParticipantPresenceService>()
        scoped<SeatingSessionFactory>()
        scoped<EntityMahjongSeatingPresenter>() bind MahjongSeatingPresenter::class
        scoped<MahjongStoolSeatService>()

        scoped<EntityMahjongPlayerInfoPresenter>() bind MahjongPlayerInfoPresenter::class
        scoped<EntityMahjongRoundInfoPresenter>() bind MahjongRoundInfoPresenter::class
        scoped<EntityTableStatusPresenter>() bind TableStatusPresenter::class
        scoped<ServerTableStatusSource>()
        scoped<EntityMahjongTileSelectionConfirmPresenter>() bind MahjongTileSelectionConfirmPresenter::class
        scoped<TableLifecycleService>()
        scoped<TableLocationValidationService>()
        scoped<MatchSettlementReplays>()
        scoped<TableSourceService>() bind TableSourceEvents::class
        scoped<TablePropRefreshScheduler>()
        scoped<TableSpaceCellScanner> { TableSpaceObstructionScanner }
        scoped<TableBlockLookup> { WorldTableBlockLookup }
        scoped<TableSpaceObstructionService>()
        scoped<TablePresentationCleaner>()
        scoped { TableWorldEntities(clearers = tableWorldEntityClearers()) }
        scoped {
            val persistence = get<TableLocationPersistence>()
            ReplacedTableWorldCleanup(entities = get(), locations = persistence::locationsWhileStopping)
        }
        scoped<BroadcastTableRemovalNotifier>() bind TableRemovalNotifier::class
        scoped<TableStateDelivery>()
        scoped<ServerTableStateDeliveryEnvironment>() bind TableStateDeliveryEnvironment::class
        scoped<OrphanedTableCleanupService>()
        scoped<PersistentTableOverlayCoordinator>()
        scoped<TableCleanupQueue>()
        scoped<TablePropRefreshQueue>()
        scoped<EntityTablePropPresenter>() bind TablePropPresenter::class

        scoped<EntityMahjongPlayerAreaPresenter>() bind MahjongPlayerAreaPresenter::class
        scoped<EntityMahjongTileWallPresenter>() bind MahjongTileWallPresenter::class

        scoped { WorldSimulationTicks() } bind GameplayAdmission::class
        scoped<TickMonotonicClock>() bind MonotonicClock::class
        scoped<ServerLoopTickScheduler>()
        scoped<WorldTickWaiter>()
    }
}

/**
 * 每一種桌上實體的世界搜尋與清除。
 *
 * @return 骰子、牌牆、牌區、桌面物件、局況、玩家資訊、等待室提示、選牌確認與暫時呈現的清除。
 */
private fun Scope.tableWorldEntityClearers(): List<TableWorldEntityClearer> = listOf(
    get<EntityMahjongDiceRollPresenter>(),
    get<EntityMahjongTileWallPresenter>(),
    get<EntityMahjongPlayerAreaPresenter>(),
    get<EntityTablePropPresenter>(),
    get<EntityMahjongRoundInfoPresenter>(),
    get<EntityTableStatusPresenter>(),
    get<EntityMahjongPlayerInfoPresenter>(),
    get<MahjongLobbyInfoPresenter>(),
    get<EntityMahjongTileSelectionConfirmPresenter>(),
    get<TablePresentationCleaner>(),
)

/**
 * 以伺服器世界找出所屬存檔的一項服務。查找本身不保存任何存檔的物件。
 *
 * @param select 從存檔的服務中取出需要的一項。
 * @return 查找函式。沒有開啟中的存檔或不在可處理業務的階段時得到 null。
 */
private fun <T : Any> WorldRuntimeHolder.businessService(select: (WorldEntryServices) -> T?): (ServerLevel) -> T? = { level ->
    find(level.server, WorldEntryKind.BUSINESS)?.services?.let(select)
}
