package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/** Jade 最近一次組成的提示框，由 [AutotestJadePlugin] 記錄。不使用 Jade 的類別，沒有安裝 Jade 時也能讀取。 */
internal object AutotestJadeTooltip {
    /** 最近一次指到的方塊位置或實體。還沒有記錄時為 null。 */
    private var target: Any? = null

    /** 最近一次的文字，一行一個元素。 */
    private var lines: List<String> = emptyList()

    /**
     * 記錄一次提示框。
     *
     * @param target 指到的方塊位置或實體。
     * @param text 提示框目前的文字，以換行分隔。空白行不記錄：Jade 顯示的模組名稱不提供文字，讀到的是空白。
     */
    fun record(target: Any, text: String) {
        this.target = target
        lines = text.lines().filter(String::isNotBlank)
    }

    /** 丟棄先前的記錄，之後讀到的一定是新組成的提示框。 */
    fun clear() {
        target = null
        lines = emptyList()
    }

    /**
     * 讀取指到 [target] 時的文字。
     *
     * @param target 方塊位置或實體。
     * @return 提示框的每一行。最近一次指到的不是它時為 null。
     */
    fun linesFor(target: Any): List<String>? = lines.takeIf { this.target == target }
}
