package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowWarmUp
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * 伺服器啟動後在背景熱身，讓第一局開局不必在伺服器主執行緒上第一次載入與執行開局的程式。
 *
 * - 先預先載入伺服器會用到的本 mod 類別，再以每條開放規則的新房間設定各跑一場看不見的開局。
 * - 同一次遊戲執行只完整做一次：類別載入後一直留著，第二次開啟存檔不需要再做。熱身中途被取消時，下次開啟存檔再從頭做。
 * - 個別步驟失敗只記警告並繼續其他步驟，不影響遊戲。
 *
 * @property preloadClasses 預先載入類別，回傳結果。
 * @property runMatch 以一份設定跑一場看不見的開局，回傳推進的步數。
 * @property clock 量測熱身花費時間的時鐘。
 */
class ServerWarmUp internal constructor(
    private val preloadClasses: () -> ReachableClassPreloader.Result,
    private val runMatch: suspend (GameConfig) -> Int,
    private val clock: MonotonicClock = MonotonicClockImpl(),
) {
    /** 熱身的進度。 */
    private val state = AtomicReference(State.IDLE)

    /** 記錄器。 */
    private val logger = mahjongCraftLogger(ServerWarmUp::class)

    /**
     * 還沒熱身過時在 [scope] 開始熱身。正在熱身或已經完成時不做任何事。
     *
     * @param scope 執行熱身的背景協程範圍。存檔關閉時取消。
     * @param configs 取得要跑的設定，在熱身開始時讀取，例如每條開放規則的新房間設定。
     * @return 開始的熱身工作；沒有開始時為 null。
     */
    fun start(scope: CoroutineScope, configs: () -> List<GameConfig>): Job? {
        if (!state.compareAndSet(State.IDLE, State.RUNNING)) return null
        return scope.launch {
            var finished = false
            try {
                warmUp(configs())
                finished = true
            } finally {
                state.set(if (finished) State.DONE else State.IDLE)
            }
        }
    }

    /**
     * 依序預先載入類別並跑每一份設定。
     *
     * @param configs 要跑的設定。
     */
    private suspend fun warmUp(configs: List<GameConfig>) {
        val started = clock.now()
        val classes = try {
            preloadClasses()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.warn("Warm-up could not preload classes", failure)
            null
        }
        var matches = 0
        for (config in configs) {
            try {
                runMatch(config)
                matches++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                logger.warn("Warm-up match failed for {}", config.ruleConfig::class.qualifiedName, failure)
            }
        }
        logger.info(
            "Warm-up finished in {} ms: preloaded {} classes ({} failed), ran {} of {} matches",
            (clock.now() - started).inWholeMilliseconds,
            classes?.loaded ?: 0,
            classes?.failed ?: 0,
            matches,
            configs.size,
        )
    }

    /** 建立正式使用的熱身。 */
    companion object {
        /** 本 mod 類別名稱的前綴，JVM 內部格式。 */
        private const val PROJECT_PACKAGE = "com/doublemoon1119/mahjongcraft/"

        /**
         * 建立正式使用的熱身：從 [roots] 預先載入本 mod 的類別，並以正式登記的規則跑看不見的開局。
         *
         * - mixin 類別不能直接載入，一律略過。
         * - 專用伺服器沒有用戶端程式，略過套件名稱含 `client` 的類別。
         *
         * @param registries 執行環境已完成登記並凍結的規則整合。
         * @param failurePolicy 判斷 AI 策略丟出的失敗能否改用固定結果。
         * @param loaderPlatform 判斷是否在用戶端執行。
         * @param roots 預先載入的起點類別，例如每次開啟存檔的伺服器服務。
         * @return 熱身。
         */
        fun create(
            registries: HeadlessFlowRegistries,
            failurePolicy: ExtensionFailurePolicy,
            loaderPlatform: LoaderPlatform,
            roots: List<Class<*>>,
        ): ServerWarmUp {
            val matches = HeadlessFlowWarmUp(registries = registries, decisionExecutor = AiDecisionExecutor.direct(failurePolicy = failurePolicy))
            val preloader = ReachableClassPreloader(
                classLoader = ServerWarmUp::class.java.classLoader,
                packagePrefix = PROJECT_PACKAGE,
                excluded = { name ->
                    ReachableClassPreloader.hasPackageSegment(name, "mixin") ||
                        (!loaderPlatform.isClient && ReachableClassPreloader.hasPackageSegment(name, "client"))
                },
            )
            return ServerWarmUp(preloadClasses = { preloader.preload(roots) }, runMatch = matches::run)
        }
    }

    /** 熱身的進度。 */
    private enum class State {
        /** 還沒開始，或上次被取消。 */
        IDLE,

        /** 正在熱身。 */
        RUNNING,

        /** 已完成。 */
        DONE,
    }
}
