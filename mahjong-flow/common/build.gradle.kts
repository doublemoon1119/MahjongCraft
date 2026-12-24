import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.mahjongcraft.public.api.abi)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.flow.api.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.model.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.event.**",
        "com.doublemoon1119.mahjongcraft.flow.common.room.model.**",
        "com.doublemoon1119.mahjongcraft.flow.common.result.**",
        "com.doublemoon1119.mahjongcraft.flow.common.error.**",
    )
    // 伺服器保存的完整對局，以及交給平台的結算呈現。擴充只會收到牌桌狀態，用不到這些。
    excludedNames.addAll(
        listOf(
            "ConcludedWinBasis",
            "ExhaustiveDrawHandDisclosure",
            "ExhaustiveDrawSettlementPlayerPresentation",
            "ExhaustiveDrawSettlementPreparation",
            "ExhaustiveDrawSettlementPresentationRequest",
            "ForcedEndConsistencyKt",
            "requireConsistentForcedEnd",
            "Game",
            "InterruptedDecisionBase",
            "MatchResult",
            "MatchResultPlayer",
            "MatchSettlementPlayerPresentation",
            "MatchSettlementPresentationRequest",
            "PendingGameTransition",
            "PlayerDecisionIdentity",
            "WonTileMove",
            "PlayerDecisionPhase",
            "RoomAdmissionState",
            "RoomParticipantIdentity",
            "RoundAccounting",
            "RoundPlayerActivity",
            "RoundResult",
            "RoundResultKind",
        ).map { "com.doublemoon1119.mahjongcraft.flow.common.game.model.$it" },
    )
}

version = libs.versions.flow.version.get()

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines)
            api(project(":mahjong-logic:mahjong-logic"))
        }

        wasmJsMain.dependencies {
            implementation(libs.kotlincrypto.hmac.sha2)
        }

        commonTest.dependencies {
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
        }
    }
}
