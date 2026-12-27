package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 滑鼠模式中各個 HUD 的位置，以合法可移動範圍的比例保存。零代表左／上界，一代表右／下界。
 * 操作按鈕、倒數與手牌分析維持預設值時，實際的位置對齊手牌與摸牌的位置。
 *
 * @property roundInfoX 本局資訊的水平位置比例。
 * @property roundInfoY 本局資訊的垂直位置比例。
 * @property automaticControlX 自動操作清單的水平位置比例。
 * @property automaticControlY 自動操作清單的垂直位置比例。
 * @property playerAcrossX 對面那一家的資訊的水平位置比例。
 * @property playerAcrossY 對面那一家的資訊的垂直位置比例。
 * @property playerLeftX 左邊那一家的資訊的水平位置比例。
 * @property playerLeftY 左邊那一家的資訊的垂直位置比例。
 * @property playerRightX 右邊那一家的資訊的水平位置比例。
 * @property playerRightY 右邊那一家的資訊的垂直位置比例。
 * @property playerSelfX 自己的資訊的水平位置比例。
 * @property playerSelfY 自己的資訊的垂直位置比例。
 * @property actionsX 操作按鈕的水平位置比例。
 * @property actionsY 操作按鈕的垂直位置比例。
 * @property countdownX 倒數的水平位置比例。
 * @property countdownY 倒數的垂直位置比例。
 * @property handAnalysisX 手牌分析的水平位置比例。
 * @property handAnalysisY 手牌分析的垂直位置比例。
 * @property settingsButtonX 設定按鈕的水平位置比例。
 * @property settingsButtonY 設定按鈕的垂直位置比例。
 * @throws IllegalArgumentException 任一位置比例不在 0 至 1（含邊界）之間時。
 */
@Serializable
data class MouseModeHudLayoutConfig(
    @SerialName("round-info-x") val roundInfoX: Double = 0.01,
    @SerialName("round-info-y") val roundInfoY: Double = 0.02,
    @SerialName("automatic-control-x") val automaticControlX: Double = 0.01,
    @SerialName("automatic-control-y") val automaticControlY: Double = 0.2,
    @SerialName("player-across-x") val playerAcrossX: Double = 0.72,
    @SerialName("player-across-y") val playerAcrossY: Double = 0.02,
    @SerialName("player-left-x") val playerLeftX: Double = 0.01,
    @SerialName("player-left-y") val playerLeftY: Double = 0.66,
    @SerialName("player-right-x") val playerRightX: Double = 0.99,
    @SerialName("player-right-y") val playerRightY: Double = 0.12,
    @SerialName("player-self-x") val playerSelfX: Double = 0.01,
    @SerialName("player-self-y") val playerSelfY: Double = 0.98,
    @SerialName("actions-x") val actionsX: Double = 0.66,
    @SerialName("actions-y") val actionsY: Double = 0.71,
    @SerialName("countdown-x") val countdownX: Double = 0.94,
    @SerialName("countdown-y") val countdownY: Double = 0.7,
    @SerialName("hand-analysis-x") val handAnalysisX: Double = 0.66,
    @SerialName("hand-analysis-y") val handAnalysisY: Double = 0.48,
    @SerialName("settings-button-x") val settingsButtonX: Double = 0.99,
    @SerialName("settings-button-y") val settingsButtonY: Double = 0.01,
) {
    init {
        MouseModeHudElement.entries.forEach { element ->
            val (x, y) = positionOf(element)
            require(x in 0.0..1.0 && y in 0.0..1.0) { "The mouse mode position of ${element.name} must be between 0.0 and 1.0" }
        }
    }

    /**
     * 一個 HUD 的位置比例。
     *
     * @param element 要查詢的 HUD。
     * @return 水平與垂直位置比例。
     */
    fun positionOf(element: MouseModeHudElement): Pair<Double, Double> = when (element) {
        MouseModeHudElement.ROUND_INFO -> roundInfoX to roundInfoY
        MouseModeHudElement.AUTOMATIC_CONTROL -> automaticControlX to automaticControlY
        MouseModeHudElement.PLAYER_ACROSS -> playerAcrossX to playerAcrossY
        MouseModeHudElement.PLAYER_LEFT -> playerLeftX to playerLeftY
        MouseModeHudElement.PLAYER_RIGHT -> playerRightX to playerRightY
        MouseModeHudElement.PLAYER_SELF -> playerSelfX to playerSelfY
        MouseModeHudElement.ACTIONS -> actionsX to actionsY
        MouseModeHudElement.COUNTDOWN -> countdownX to countdownY
        MouseModeHudElement.HAND_ANALYSIS -> handAnalysisX to handAnalysisY
        MouseModeHudElement.SETTINGS_BUTTON -> settingsButtonX to settingsButtonY
    }

    /**
     * 移動一個 HUD。
     *
     * @param element 要移動的 HUD。
     * @param x 水平位置比例。
     * @param y 垂直位置比例。
     * @return 新的位置設定。
     */
    fun withPosition(element: MouseModeHudElement, x: Double, y: Double): MouseModeHudLayoutConfig = when (element) {
        MouseModeHudElement.ROUND_INFO -> copy(roundInfoX = x, roundInfoY = y)
        MouseModeHudElement.AUTOMATIC_CONTROL -> copy(automaticControlX = x, automaticControlY = y)
        MouseModeHudElement.PLAYER_ACROSS -> copy(playerAcrossX = x, playerAcrossY = y)
        MouseModeHudElement.PLAYER_LEFT -> copy(playerLeftX = x, playerLeftY = y)
        MouseModeHudElement.PLAYER_RIGHT -> copy(playerRightX = x, playerRightY = y)
        MouseModeHudElement.PLAYER_SELF -> copy(playerSelfX = x, playerSelfY = y)
        MouseModeHudElement.ACTIONS -> copy(actionsX = x, actionsY = y)
        MouseModeHudElement.COUNTDOWN -> copy(countdownX = x, countdownY = y)
        MouseModeHudElement.HAND_ANALYSIS -> copy(handAnalysisX = x, handAnalysisY = y)
        MouseModeHudElement.SETTINGS_BUTTON -> copy(settingsButtonX = x, settingsButtonY = y)
    }
}
