plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.mahjongcraft.public.api.abi)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.flow.network.dto.api.**",
        "com.doublemoon1119.mahjongcraft.flow.network.dto.rule.**",
        "com.doublemoon1119.mahjongcraft.flow.network.dto.component.**",
    )
    // 規則專屬的資料與牌譜查詢、重播不屬於擴充使用的牌局資料。
    excludedNames.addAll(
        "com.doublemoon1119.mahjongcraft.flow.network.dto.rule.riichi.**",
        "com.doublemoon1119.mahjongcraft.flow.network.dto.rule.taiwan.**",
    )
}

version = libs.versions.flow.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":mahjong-logic"))
            implementation(project(":mahjong-flow:mahjong-flow-common"))
            implementation(libs.kotlinx.serialization.json)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(project(":testing:testing-mahjong-logic"))
            implementation(project(":testing:testing-mahjong-flow"))
        }
    }
}
