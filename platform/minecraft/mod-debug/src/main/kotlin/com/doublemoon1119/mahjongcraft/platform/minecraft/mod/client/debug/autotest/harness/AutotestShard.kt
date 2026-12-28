package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/**
 * 把步驟分成 [count] 份、只執行其中第 [index] 份，由系統屬性 [PROPERTY] 決定。
 *
 * - 每一份在各自的遊戲中執行，例如在不同的機器上。全部份數合起來執行每個步驟。
 * - 同樣的步驟、需求與時間每次分配的結果都相同，各份不必互相溝通。
 *
 * @property index 第幾份，從 1 起算。
 * @property count 總份數。
 */
internal data class AutotestShard(val index: Int, val count: Int) {
    init {
        require(count >= 1 && index in 1..count) { "The shard must be between 1/$count and $count/$count: $index/$count" }
    }

    /**
     * 這一份要執行的步驟。
     *
     * @param steps 要分配的步驟，依執行順序。
     * @return 這一份的步驟的識別碼，依執行順序，見 [assign]。
     */
    fun select(steps: List<Step>): List<String> = assign(steps, count)[index - 1]

    /**
     * 分配時看的步驟資料。
     *
     * @property id 步驟識別碼。
     * @property requires 需要的步驟，見 [AutotestStep.requires]。
     * @property seconds 預計的時間（秒）。
     */
    data class Step(val id: String, val requires: Set<String>, val seconds: Int)

    companion object {
        /** 開發執行以這個系統屬性指定第幾份與總份數，例如 `1/2`。沒有時執行全部步驟。 */
        const val PROPERTY: String = "mahjongcraft.autotest.shard"

        /** 目前這次執行的分法，執行全部步驟時為 null。 */
        val current: AutotestShard? by lazy { parse(System.getProperty(PROPERTY)) }

        /**
         * 解析屬性值。
         *
         * @param value 系統屬性的值，格式為 `第幾份/總份數`。不存在時為 null。
         * @return 分配方式。沒有指定時為 null。
         * @throws IllegalArgumentException 格式不對，或第幾份不在總份數之內時拋出。
         */
        fun parse(value: String?): AutotestShard? {
            val trimmed = value?.trim().orEmpty().ifEmpty { return null }
            val numbers = trimmed.split('/').map { it.toIntOrNull() }
            val index = numbers.first()
            val count = numbers.last()
            require(numbers.size == 2 && index != null && count != null) { "The shard must look like 1/2: $value" }
            return AutotestShard(index = index, count = count)
        }

        /**
         * 把步驟分成 [count] 份。
         *
         * - 從最花時間的步驟開始，依序放進放完之後總時間最短的一份；一樣短時放進前面的一份。
         * - 步驟需要的步驟（包括它們需要的）放進同一份，已經在那一份時不重複計算時間。
         * - 有步驟需要的步驟不單獨分配，跟著需要它的步驟走，所以可能同時在幾份中。其他步驟都剛好在一份中。
         * - 每一份內維持原本的執行順序。步驟比份數少時，有些份沒有步驟。
         *
         * @param steps 要分配的步驟，依執行順序。
         * @param count 份數。
         * @return 各份的步驟的識別碼，共 [count] 份。
         * @throws IllegalArgumentException 需要的步驟不在 [steps] 中，或沒有排在需要它的步驟之前時拋出。
         */
        fun assign(steps: List<Step>, count: Int): List<List<String>> {
            val closures = closures(steps)
            val required = steps.flatMapTo(mutableSetOf()) { it.requires }
            val seconds = steps.associate { it.id to it.seconds }
            val parts = List(count) { mutableSetOf<String>() }
            steps.filter { it.id !in required }.sortedByDescending { it.seconds }.forEach { step ->
                val needed = closures.getValue(step.id)
                parts.minBy { part -> (part + needed).sumOf(seconds::getValue) } += needed
            }
            return parts.map { part -> steps.map(Step::id).filter(part::contains) }
        }

        /**
         * 選到的步驟和它們需要的全部步驟。
         *
         * @param steps 全部步驟，依執行順序。
         * @param selected 指定識別碼的步驟是否選到。
         * @return 要分配的步驟，依執行順序。
         * @throws IllegalArgumentException 與 [assign] 相同。
         */
        fun withRequired(steps: List<Step>, selected: (String) -> Boolean): List<Step> {
            val needed = closures(steps).filterKeys(selected).values.flatten().toSet()
            return steps.filter { it.id in needed }
        }

        /** 各步驟和它需要的全部步驟。需要的步驟排在前面，所以依序看過一次就齊全。 */
        private fun closures(steps: List<Step>): Map<String, Set<String>> {
            val closures = mutableMapOf<String, Set<String>>()
            steps.forEach { step ->
                closures[step.id] = step.requires.flatMapTo(mutableSetOf(step.id)) { id ->
                    requireNotNull(closures[id]) { "Step ${step.id} requires $id, which does not come before it" }
                }
            }
            return closures
        }
    }
}
