plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

/** 主專案的範例規則。同一份程式碼在主專案引用原始碼模組，在這裡改用發布的函式庫。 */
val exampleRule = rootDir.resolve("../example/rule/src")

kotlin {
    sourceSets {
        // 依賴與 example/rule 的說明相同，照著範例撰寫擴充的專案也只需要這些。
        commonMain {
            kotlin.srcDir(exampleRule.resolve("commonMain/kotlin"))
            dependencies {
                implementation("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
                implementation(libs.kotlinx.serialization.json)
            }
        }

        // 只使用公開 API、不引用內建規則的範例測試。
        commonTest {
            kotlin.srcDir(exampleRule.resolve("commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/integration"))
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
                implementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:${libs.versions.extension.api.version.get()}")
            }
        }
    }
}
