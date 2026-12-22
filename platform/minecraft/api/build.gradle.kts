plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.public.api.abi)
    alias(libs.plugins.mahjongcraft.published.minecraft.api)
}

description = "API for mods that extend MahjongCraft, the same for every Minecraft version and without Minecraft classes. " +
    "Never bundle it: the installed MahjongCraft mod provides the classes."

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
