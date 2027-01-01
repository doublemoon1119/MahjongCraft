package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.MahjongTileCollisionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.ServerSelectableRules
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer

/**
 * 指令與設定畫面共用的伺服器設定修改。
 *
 * @property configManager 寫入設定檔並使設定生效。
 * @property tileCollision 把碰撞設定套用到已載入的麻將牌。
 * @property selectableRules 提供可以開放的規則。
 * @property dispatchers 提供伺服器主執行緒。
 */
internal class ServerConfigChangeService(
    private val configManager: ServerConfigManager,
    private val tileCollision: MahjongTileCollisionService,
    private val selectableRules: ServerSelectableRules,
    private val dispatchers: CoroutineDispatchers,
) {
    /** 記錄誰改了哪些設定。 */
    private val logger = mahjongCraftLogger(ServerConfigChangeService::class)

    /** 目前生效的設定。 */
    val current: MinecraftServerConfig
        get() = configManager.current

    /** 可以開放的規則模組 ID。 */
    val availableRuleModuleIds: List<String>
        get() = selectableRules.availableRuleModuleIds

    /**
     * 把輸入的文字轉成設定的值。
     *
     * @param setting 設定。
     * @param text 輸入的文字。
     * @return 標準的值。不接受時為 null；開放的規則不接受伺服器沒有的規則，已經寫在設定中的除外。
     */
    fun parse(setting: ServerConfigSetting, text: String): String? {
        val value = setting.input.parse(text) ?: return null
        if (setting.input != ServerConfigSettingInput.Rules) return value
        val known = availableRuleModuleIds + current.selectableRuleModuleIds
        return value.takeIf { ServerConfigSettingInput.Rules.idsOf(it).all(known::contains) }
    }

    /**
     * 修改設定，成功後套用到已載入的麻將牌。
     *
     * @param server 這個存檔的伺服器。
     * @param requestedBy 要求修改的人，寫在日誌中。
     * @param baseline 修改時根據的值。
     * @param changes 要改的設定與標準的值。
     * @param confirmed 是否已確認後果。
     * @return 修改的結果。
     */
    suspend fun change(
        server: MinecraftServer,
        requestedBy: String,
        baseline: Map<ServerConfigSetting, String>,
        changes: Map<ServerConfigSetting, String>,
        confirmed: Boolean,
    ): ServerConfigChangeResult {
        val result = configManager.update(baseline = baseline, changes = changes, confirmed = confirmed)
        if (result is ServerConfigChangeResult.Applied && result.before != result.after) {
            // 以目前生效的設定套用，較早完成的修改不會把較新的值蓋回去。
            withContext(dispatchers.main) { tileCollision.applyToLoaded(server, configManager.current) }
            val changed = ServerConfigSetting.entries.filter { it.read(result.before) != it.read(result.after) }
            logger.info("Server config changed by {}: {}", requestedBy, changed.joinToString { "${it.id} ${it.read(result.before)} -> ${it.read(result.after)}" })
        }
        return result
    }
}
