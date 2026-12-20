package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriberDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.isolatedExtensionCall

/**
 * [TablePropDescriberRegistry] 的記憶體實作。
 *
 * 登記的描述在呼叫失敗時視為桌上沒有由規則描述的物件，不中斷桌面演出或牌譜記錄。失敗是否隔離由 [failurePolicy]
 * 判斷，隔離的失敗交給 [failureReporter] 記錄。
 *
 * @property failurePolicy 判斷擴充丟出的失敗能否隔離。
 * @property failureReporter 記錄隔離的失敗。
 */
class TablePropDescriberRegistryImpl(
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureReporter: ExtensionCallFailureReporter,
) : TablePropDescriberRegistry {
    /** 依規則模組識別碼索引的描述。 */
    private val describers = mutableMapOf<String, TablePropDescriber>()

    override val registrationKeys: Set<String> get() = describers.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: TablePropDescriberDefinition) {
        val ruleModuleId = definition.ruleModuleId
        val describer = definition.describer
        check(!isFrozen) { "Table prop describer registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
        val isolated = TablePropDescriber { tableState, tileFaces ->
            isolatedExtensionCall(
                failurePolicy = failurePolicy,
                failureReporter = failureReporter,
                extensionPoint = "table prop describer",
                registrationId = ruleModuleId,
                fallback = { emptyList() },
            ) { describer.describe(tableState, tileFaces) }
        }
        require(describers.putIfAbsent(ruleModuleId, isolated) == null) { "Duplicate table prop describer: $ruleModuleId" }
    }

    override fun find(ruleModuleId: String): TablePropDescriber? = describers[ruleModuleId]

    override fun freeze() {
        isFrozen = true
    }
}
