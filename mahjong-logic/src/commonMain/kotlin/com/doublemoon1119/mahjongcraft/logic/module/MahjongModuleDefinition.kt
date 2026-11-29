package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.reflect.KClass

/**
 * 保存規則配置型別、穩定模組 ID 與建立函式。解析配置時才建立規則模組。
 *
 * [factory] 每次解析配置都會呼叫，可能被不同對局同時呼叫，例如多桌的 AI 同時決策時，所以必須能跨執行緒使用：
 * 不要在呼叫之間共用可變的狀態，例如共用同一個可變的建構器。
 *
 * @param T 規則配置的具體型別。
 * @property configClass 規則配置的具體型別。
 * @property id 跨執行期穩定的規則模組識別碼。
 * @property factory 解析配置時建立規則模組的工廠。
 */
data class MahjongModuleDefinition<T : MahjongRuleConfig>(
    val configClass: KClass<T>,
    val id: String,
    val factory: (T, String) -> MahjongRuleModule<T>,
)
