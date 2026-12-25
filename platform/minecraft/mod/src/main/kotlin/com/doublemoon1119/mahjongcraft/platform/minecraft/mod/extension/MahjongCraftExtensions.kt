package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.ai.AiStrategyAvailability
import com.doublemoon1119.mahjongcraft.ai.ConflictingRuleDefault
import com.doublemoon1119.mahjongcraft.ai.UnusableRuleDefault
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationCategory
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationReport
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationReportFormatter
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationSource
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.extension.mergeRegistrationSources
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.extension.platform.aiRuleDefaultRegistrationId
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftMahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftPresentationRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RulePresentationRequirements
import org.koin.core.Koin

/**
 * 依序登記規則、Minecraft 呈現與原生整合三層擴充，與載入器無關。第三方擴充由載入器找出後傳入。
 *
 * 1. [MahjongExtensionBootstrap] 先登記規則中立的內建整合。
 * 2. [BundledMahjongExtensions] 與第三方 extension 依序經由同一組回呼登記，取得 runtime 實際使用的同一批 registry。
 * 3. 全部成功後由 [MahjongExtensionBootstrap] 凍結 registry。
 *
 * 啟動 log 依來源列出所有啟用的登記：INFO 只列每個來源的筆數，DEBUG 另外列出完整內容。
 */
internal object MahjongCraftExtensions {
    /** 擴充登記結果使用的 logger。 */
    private val logger = mahjongCraftLogger(MahjongCraftExtensions::class)

    /**
     * 完成一次 runtime registry 初始化並輸出來源摘要。
     *
     * @param koin 目前執行環境的依賴容器，提供各層 registry。
     * @param discover 由載入器找出第三方擴充與宣告它們的 mod。登記失敗時，記錄寫出失敗的擴充由哪個 mod 宣告。
     */
    fun initializeAndReport(koin: Koin, discover: (ExtensionFailurePolicy) -> List<LoadedExtension<MahjongExtension>>) {
        val coreRegistries = koin.get<CoreExtensionRegistries>()
        val failurePolicy = koin.get<ExtensionFailurePolicy>()
        val extensions = discover(failurePolicy)
        try {
            val presentationRegistries = koin.get<MinecraftPresentationRegistries>()
            val result = initialize(
                coreRegistries = coreRegistries,
                presentationRegistries = presentationRegistries,
                nativeRegistries = koin.get<NativeExtensionRegistries>(),
                mahjongStoolSeatProvider = koin.get<MahjongStoolSeatProvider>(),
                failurePolicy = failurePolicy,
                extensions = extensions.map { it.instance },
            )
            coreRegistries.aiStrategyRegistry.unusableRuleDefaults().forEach { logger.warn(unusableRuleDefaultMessage(it, result.sources)) }
            coreRegistries.aiStrategyRegistry.conflictingRuleDefaults().forEach { logger.warn(conflictingRuleDefaultMessage(it, result.sources)) }
            presentationRegistries.tableTileLayoutProfileRegistry.centreDiscardReasons().forEach { (ruleModuleId, reason) ->
                logger.warn(centreDiscardMessage(ruleModuleId, reason))
            }
            val report = ExtensionRegistrationReport(result.sources)
            logger.info(ExtensionRegistrationReportFormatter.formatSummary(report))
            if (logger.isDebugEnabled) {
                logger.debug(ExtensionRegistrationReportFormatter.formatDetails(report))
            }
        } catch (cause: Exception) {
            val source = DeclaredExtensions.failedExtensionSource(cause, extensions) { it.id }
            logger.error("Failed to initialize Mahjong extensions$source", cause)
            throw cause
        }
    }

    /**
     * 說明規則的桌面牌位配置已棄用，因為散放的牌河要放進桌子中央才有位置。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @param reason 放進桌子中央的原因與調整方式。
     * @return 記錄用的訊息。
     */
    @RemoveIn("0.5.0", "Remove the warning; registration rejects such profiles.")
    internal fun centreDiscardMessage(ruleModuleId: String, reason: String): String = "The table tile layout profile of $ruleModuleId is deprecated: $reason. MahjongCraft 0.5.0 will reject it."

    /**
     * 說明規則指定的預設 AI 策略為什麼不能使用。
     *
     * @param ruleDefault 不能使用的規則預設策略。
     * @param sources 這次啟動的登記來源，用來找出指定它的擴充。
     * @return 記錄用的訊息。
     */
    internal fun unusableRuleDefaultMessage(ruleDefault: UnusableRuleDefault, sources: List<ExtensionRegistrationSource>): String {
        val source = ruleDefaultSource(ruleDefault.ruleModuleId, ruleDefault.strategyKey, sources)
        val reason = when (ruleDefault.availability) {
            AiStrategyAvailability.UNKNOWN -> "it is not registered"
            else -> "it is not for this rule"
        }
        return "Extension ${source?.extensionId} names ${ruleDefault.strategyKey} as the default AI strategy of ${ruleDefault.ruleModuleId}, " +
            "but $reason. The rule uses the MahjongCraft default instead."
    }

    /**
     * 說明規則被指定了不同的預設 AI 策略。
     *
     * @param ruleDefault 被指定了不同策略的規則。
     * @param sources 這次啟動的登記來源，用來找出第一個指定每個策略的擴充。之後指定相同策略的擴充不會另外列出。
     * @return 記錄用的訊息。
     */
    internal fun conflictingRuleDefaultMessage(ruleDefault: ConflictingRuleDefault, sources: List<ExtensionRegistrationSource>): String {
        val choices = ruleDefault.strategyKeys.joinToString { strategyKey ->
            "$strategyKey (first named by extension ${ruleDefaultSource(ruleDefault.ruleModuleId, strategyKey, sources)?.extensionId})"
        }
        return "Extensions name different default AI strategies for ${ruleDefault.ruleModuleId}: $choices. " +
            "None of them is used; the rule uses the MahjongCraft default instead."
    }

    /**
     * 找出指定規則預設策略的登記來源。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @param strategyKey 被指定的策略。
     * @param sources 這次啟動的登記來源。
     * @return 第一個指定它的來源；找不到時為 null。
     */
    private fun ruleDefaultSource(ruleModuleId: String, strategyKey: String, sources: List<ExtensionRegistrationSource>): ExtensionRegistrationSource? {
        val registrationId = aiRuleDefaultRegistrationId(ruleModuleId, strategyKey)
        return sources.firstOrNull { source -> source.categories.any { registrationId in it.registrationIds } }
    }

    /**
     * 使用明確提供的 [extensions] 初始化，供平台測試驗證組裝順序。
     *
     * - 所有相依都必須由呼叫端明確提供，測試與正式啟動共用相同的註冊路徑。
     * - 各層啟動流程成功後各自凍結。後續層失敗時中止啟動，不回滾先前層的登記，也不重試。
     * - Minecraft 呈現登記完成後，檢查每個可選規則都能在麻將桌上呈現（[RulePresentationRequirements]），不符合時中止啟動。
     *
     * @return 規則、Minecraft 呈現與原生整合依來源合併後的所有登記。
     * @param coreRegistries 規則核心 registry 集合。
     * @param presentationRegistries Minecraft 呈現 registry 集合。
     * @param nativeRegistries 原生整合 registry 集合。
     * @param mahjongStoolSeatProvider 內建麻將凳座位 provider。
     * @param failurePolicy 判斷登記回呼丟出的失敗能否包成帶擴充識別碼的註冊例外。
     * @param extensions 要額外登記的 extension。
     */
    internal fun initialize(
        coreRegistries: CoreExtensionRegistries,
        presentationRegistries: MinecraftPresentationRegistries,
        nativeRegistries: NativeExtensionRegistries,
        mahjongStoolSeatProvider: MahjongStoolSeatProvider,
        failurePolicy: ExtensionFailurePolicy,
        extensions: Iterable<MahjongExtension>,
    ): MahjongCraftExtensionRegistrationResult {
        val discoveredExtensions = extensions.toList()
        val coreSources = MahjongExtensionBootstrap.registerAndFreeze(
            extensions = buildList {
                addAll(BundledMahjongExtensions.all)
                addAll(discoveredExtensions)
            },
            registries = coreRegistries,
            failurePolicy = failurePolicy,
        )

        // 同一個第三方類別可同時實作 MahjongExtension 與 MinecraftMahjongExtension，
        // 載入器不需要另外找第二種擴充。
        val minecraftResult = MinecraftMahjongExtensionBootstrap.registerAndFreeze(
            extensions = buildList {
                addAll(BundledMinecraftMahjongExtensions.all)
                discoveredExtensions.filterIsInstanceTo<MinecraftMahjongExtension, _>(this)
            },
            registries = presentationRegistries,
            failurePolicy = failurePolicy,
        )
        RulePresentationRequirements.verifySelectableRules(
            presentations = presentationRegistries.gameConfigPresentationRegistry,
            moduleRegistry = coreRegistries.moduleRegistry,
        )
        val minecraftSources = minecraftResult.sources.map { source ->
            ExtensionRegistrationSource(
                extensionId = source.extensionId,
                categories = source.categories.map { category ->
                    ExtensionRegistrationCategory(category.id, category.displayName, category.registrationIds)
                },
            )
        }
        val nativeSources = NativeMahjongExtensionBootstrap.registerAndFreeze(
            extensions = discoveredExtensions.filterIsInstance<NativeMahjongExtension>(),
            registries = nativeRegistries,
            builtIn = BuiltInNativeMahjongExtension(
                seatProvider = mahjongStoolSeatProvider,
                tileAssets = presentationRegistries.tileAssetRegistry,
                componentViews = coreRegistries.persistenceRegistries.componentViews,
                tileLayoutProfiles = presentationRegistries.tableTileLayoutProfileRegistry,
            ),
            failurePolicy = failurePolicy,
        )
        return MahjongCraftExtensionRegistrationResult(
            sources = mergeRegistrationSources(coreSources, minecraftSources, nativeSources),
        )
    }
}

/**
 * 擴充初始化完成後，規則、Minecraft 呈現與原生整合依來源合併的所有登記。
 *
 * @property sources 內建登記在前，接著依登記順序排列每個 extension。
 */
internal data class MahjongCraftExtensionRegistrationResult(
    val sources: List<ExtensionRegistrationSource>,
)
