package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.automatic.BuiltInMinecraftAutomaticControlIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlDisplayResolver
import net.minecraft.network.chat.Component

/** HUD 預覽中，自動操作清單的項目名稱。 */
internal object AutomaticControlPreviewLabels {
    /** 不知道目前的對局支援哪些項目時，當作範例的內建項目。 */
    private val SAMPLE_IDS = setOf(
        BuiltInAutomaticControlIds.AUTO_WIN,
        BuiltInAutomaticControlIds.DECLINE_CALLS,
        BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
    )

    /**
     * 列出項目名稱，自動理牌在最前面。
     *
     * @param displays 自動操作顯示解析器。
     * @param ruleModuleId 對局的規則。不在對局中時為 null。
     * @param supported 對局支援的項目。不在對局中時為 null，以內建項目當作範例。
     * @return 項目名稱。
     */
    fun of(displays: AutomaticControlDisplayResolver, ruleModuleId: String? = null, supported: Set<String>? = null): List<Component> {
        val sortId = BuiltInMinecraftAutomaticControlIds.AUTO_SORT_HAND
        return listOf(displays.resolve(ruleModuleId, sortId).label) + displays.resolveAll(ruleModuleId, (supported ?: SAMPLE_IDS) - sortId).map { it.label }
    }
}
