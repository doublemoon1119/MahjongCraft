package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DefaultGameConfigProvider
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.SelectableRules
import java.util.concurrent.atomic.AtomicReference

/**
 * 依目前伺服器設定提供開放的規則。每次讀取都用當下的設定，所以重新載入設定後立刻生效。
 *
 * 設定中被忽略的 ID 每份設定只記一次警告。
 *
 * @property configState 目前生效的伺服器設定。
 * @property presentations 判斷哪些規則可在房間畫面選取，並提供規則的預設設定。
 * @property moduleRegistry 從規則設定找出規則模組。
 * @property defaultGameConfigProvider 新房間原本的預設設定。
 */
class ServerSelectableRules(
    private val configState: MinecraftServerConfigState,
    private val presentations: GameConfigPresentationRegistry,
    private val moduleRegistry: MahjongModuleRegistry,
    private val defaultGameConfigProvider: DefaultGameConfigProvider,
) {
    /** 已經記過警告的設定清單。 */
    private val warnedConfiguration = AtomicReference<List<String>?>(null)

    /**
     * 目前開放的規則。
     *
     * @return 依目前設定決定的開放規則。
     */
    fun current(): SelectableRules {
        val configured = configState.current.selectableRuleModuleIds
        val selectable = presentations.ruleModuleIds.filter { presentations.find(it)?.selectable == true }
        val rules = SelectableRules.resolve(configured = configured, selectable = selectable)
        if (rules.ignoredRuleModuleIds.isNotEmpty() && warnedConfiguration.getAndSet(configured) != configured) {
            logger.warn(
                "Ignored unknown or unselectable rules in rules.selectable: {}; open rules: {}",
                rules.ignoredRuleModuleIds,
                rules.openRuleModuleIds,
            )
        }
        return rules
    }

    /**
     * 規則設定的規則是否開放。
     *
     * @param config 房間設定。
     * @return 開放時為 true。
     */
    fun isOpen(config: GameConfig): Boolean = current().isOpen(moduleRegistry.getModule(config.ruleConfig).id)

    /**
     * 新房間的設定：原本的預設規則開放時照用；否則改用第一條開放規則的預設設定。
     *
     * @return 新房間的設定。
     */
    fun newRoomConfig(): GameConfig {
        val defaults = defaultGameConfigProvider.create()
        val rules = current()
        if (rules.isOpen(moduleRegistry.getModule(defaults.ruleConfig).id)) return defaults
        val replacement = rules.openRuleModuleIds.firstNotNullOfOrNull(presentations::find) ?: return defaults
        return defaultConfig(replacement, defaults)
    }

    /**
     * 每條開放規則開新房間時採用的設定：與原本預設設定同一條規則時照用原本的預設設定，其餘用規則自己的預設設定。
     *
     * @return 依開放規則的順序排列的設定。
     */
    fun openRuleDefaultConfigs(): List<GameConfig> {
        val defaults = defaultGameConfigProvider.create()
        val defaultRuleId = moduleRegistry.getModule(defaults.ruleConfig).id
        return current().openRuleModuleIds.mapNotNull { ruleId ->
            if (ruleId == defaultRuleId) defaults else presentations.find(ruleId)?.let { defaultConfig(it, defaults) }
        }
    }

    /**
     * 規則的預設設定，共用流程設定從 [defaults] 換成這條規則的預設。
     *
     * @param definition 規則的設定呈現定義。
     * @param defaults 新房間原本的預設設定。
     * @return 這條規則的預設設定。
     */
    private fun defaultConfig(definition: GameConfigPresentationDefinition, defaults: GameConfig): GameConfig {
        val ruleConfig = definition.defaultRuleConfig()
        return GameConfig(
            ruleConfig = ruleConfig,
            flowConfig = presentations.defaultFlowConfig(
                ruleModuleId = definition.ruleModuleId,
                ruleConfig = ruleConfig,
                current = defaults.flowConfig,
            ),
        )
    }

    private companion object {
        /** 這個類別的記錄器。 */
        val logger = mahjongCraftLogger(ServerSelectableRules::class)
    }
}
