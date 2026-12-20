plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.wasm.check)
    alias(libs.plugins.mahjongcraft.public.api.abi)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.flow.api.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.model.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.history.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.event.**",
        "com.doublemoon1119.mahjongcraft.flow.common.room.model.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.random.**",
        "com.doublemoon1119.mahjongcraft.flow.common.result.**",
        "com.doublemoon1119.mahjongcraft.flow.common.error.**",
    )
    // 牌譜查詢與重播不屬於擴充使用的牌局資料。
    excludedNames.addAll(
        "com.doublemoon1119.mahjongcraft.flow.common.game.history.query.**",
        "com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.**",
    )
}

version = libs.versions.flow.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines)
            implementation(project(":mahjong-logic:mahjong-logic"))
        }

        // wasmJs 目標只在 core target 存在，見 mahjongcraft.wasm-check。
        matching { it.name == "wasmJsMain" }.configureEach {
            dependencies {
                implementation(libs.kotlincrypto.hmac.sha2)
            }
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
