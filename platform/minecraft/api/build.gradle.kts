plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.public.api.abi)
}

publicApiAbi {
    includedNames.add("com.doublemoon1119.mahjongcraft.platform.minecraft.api.**")
}

kotlin {
    jvm()

    sourceSets {
        commonMain {
            dependencies {
                api(project(":mahjong-logic:mahjong-logic"))
                api(project(":mahjong-flow:mahjong-flow-common"))
            }
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
