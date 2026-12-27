package com.doublemoon1119.mahjongcraft.platform.minecraft.table.info

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoMessageDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.isolatedExtensionCall

/**
 * [RoundInfoLineDisplayRegistry] 的記憶體實作。
 *
 * 規則的局況顯示行 provider 失敗時視為沒有顯示行，不中斷局況顯示或牌譜記錄。失敗是否隔離由 [failurePolicy] 判斷，
 * 隔離的失敗交給 [failureReporter] 記錄。
 *
 * @property failurePolicy 判斷擴充丟出的失敗能否隔離。
 * @property failureReporter 記錄隔離的失敗。
 */
class RoundInfoLineDisplayRegistryImpl(
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureReporter: ExtensionCallFailureReporter,
) : RoundInfoLineDisplayRegistry {
    /** 依局況顯示行 key 索引的翻譯資訊。 */
    private val displays = mutableMapOf<String, RoundInfoLineDisplay>()

    /** 規則訊息 ID 對應的翻譯定義。 */
    private val messages = mutableMapOf<String, RoundInfoMessageDefinition>()

    /** 規則模組 ID 對應的局況顯示行 provider。 */
    private val providers = mutableMapOf<String, RoundInfoLineProvider>()

    override val registrationKeys: Set<String>
        get() = buildSet {
            displays.keys.mapTo(this) { "line:$it" }
            messages.keys.mapTo(this) { "message:$it" }
            providers.keys.mapTo(this) { "provider:$it" }
        }

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: RoundInfoLineDisplayDefinition) {
        val key = definition.key
        val display = definition.display
        check(!isFrozen) { "Round info line display registry is frozen" }
        NamespacedId.requireValid(key) { "Round info line key must be namespaced: $key" }
        require(displays.putIfAbsent(key, display) == null) { "Duplicate round info line display: $key" }
    }

    override fun register(definition: RoundInfoLineProviderDefinition) {
        val ruleModuleId = definition.ruleModuleId
        val provider = definition.provider
        check(!isFrozen) { "Round info line display registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Round info provider rule module ID must be namespaced: $ruleModuleId" }
        require(providers.putIfAbsent(ruleModuleId, provider) == null) {
            "Duplicate round info provider: $ruleModuleId"
        }
    }

    override fun register(definition: RoundInfoMessageDefinition) {
        val id = definition.id
        check(!isFrozen) { "Round info line display registry is frozen" }
        NamespacedId.requireValid(id) { "Round info message ID must be namespaced: $id" }
        require(messages.putIfAbsent(id, definition) == null) { "Duplicate round info message: $id" }
    }

    override fun find(key: String): RoundInfoLineDisplay? = displays[key]

    override fun findMessage(id: String): RoundInfoMessageDefinition? = messages[id]

    override fun buildLines(ruleModuleId: String, tableState: TableState): List<RoundInfoLine> = call(ruleModuleId, emptyList()) { it.buildLines(tableState) }

    override fun buildTableLines(ruleModuleId: String, tableState: TableState): List<RoundInfoLine> = call(ruleModuleId, emptyList()) { it.buildTableLines(tableState) }

    override fun maximumFaceUpWallTiles(ruleModuleId: String, tableState: TableState): Int = call(ruleModuleId, 0) { it.maximumFaceUpWallTiles(tableState) }.coerceAtLeast(0)

    /**
     * 隔離失敗並呼叫規則的 provider。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param fallback 未註冊或失敗時的結果。
     * @param read 向 provider 取得結果。
     * @return provider 的結果。未註冊或失敗時為 [fallback]。
     */
    private fun <T> call(ruleModuleId: String, fallback: T, read: (RoundInfoLineProvider) -> T): T {
        val provider = providers[ruleModuleId] ?: return fallback
        return isolatedExtensionCall(
            failurePolicy = failurePolicy,
            failureReporter = failureReporter,
            extensionPoint = "round info line provider",
            registrationId = ruleModuleId,
            fallback = { fallback },
        ) { read(provider) }
    }

    override fun freeze() {
        isFrozen = true
    }
}
