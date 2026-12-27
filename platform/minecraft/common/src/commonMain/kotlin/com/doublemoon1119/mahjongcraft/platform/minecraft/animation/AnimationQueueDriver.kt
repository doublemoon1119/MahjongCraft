package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

/**
 * 動畫佇列的純邏輯處理核心，不依賴任何 Minecraft API——真正的座標／姿態／render 欄位變更（副作用）
 * 由呼叫端（`AnimatedMahjongEntity`）依 [AnimationQueueTickResult] 執行，這裡只負責「依目前佇列與
 * game time，這個 tick 該往前推進到什麼狀態」這個純粹的判斷，讓佇列的到期／推進邏輯可以脫離
 * `Entity`／`World` 獨立測試。
 */
object AnimationQueueDriver {
    /**
     * 取得佇列最後排定的自訂狀態，不推進動畫或執行副作用。
     *
     * @param C 自訂狀態型別。
     * @param queue 目前尚未完成的動畫步驟。
     * @param currentState 沒有排定自訂狀態時採用的目前值。
     * @return 最後一筆自訂狀態。沒有時為 currentState。
     */
    fun <C> finalCustomState(queue: List<AnimationStep<C>>, currentState: C): C = queue.fold(currentState) { state, step ->
        if (step is AnimationStep.Custom) step.step else state
    }

    /**
     * 取得佇列最後排定的定位，不推進動畫或執行副作用。
     *
     * @param queue 目前尚未完成的動畫步驟。
     * @return 最後一筆定位。沒有排定時為 null，實體留在目前位置。
     */
    fun finalTeleport(queue: List<AnimationStep<*>>): AnimationStep.Teleport? = queue.filterIsInstance<AnimationStep.Teleport>().lastOrNull()

    /**
     * 從 [queue] 移除 [step] 這個步驟物件本身。內容相同的其他步驟與其餘步驟都不動。
     *
     * @param C 實體專屬自訂步驟的資料型別。
     * @param queue 目前待執行的步驟。
     * @param step 先前排入的步驟物件。
     * @return 移除後的新佇列。佇列裡沒有這個物件時為 null。
     */
    fun <C> withoutStep(queue: List<AnimationStep<C>>, step: AnimationStep<C>): List<AnimationStep<C>>? {
        val index = queue.indexOfFirst { it === step }
        if (index < 0) return null
        return queue.filterIndexed { queuedIndex, _ -> queuedIndex != index }
    }

    /**
     * 把 [steps] 附加至 [queue]，並把相鄰的 [AnimationStep.WaitUntil] 合併成較晚的絕對時間。等待之間若有
     * 任何實際動作就維持原序，避免改變不同動畫階段的時間語意。
     *
     * @param C 實體專屬自訂步驟的資料型別。
     * @param queue 目前待執行的步驟。
     * @param steps 要依序附加的步驟。
     * @return 合併相鄰等待步驟後的新佇列。
     */
    fun <C> append(
        queue: List<AnimationStep<C>>,
        steps: List<AnimationStep<C>>,
    ): List<AnimationStep<C>> = buildList {
        addAll(queue)
        steps.forEach { step ->
            val previousWait = lastOrNull() as? AnimationStep.WaitUntil
            if (step is AnimationStep.WaitUntil && previousWait != null) {
                if (step.gameTime > previousWait.gameTime) {
                    removeAt(lastIndex)
                    add(step)
                }
            } else {
                add(step)
            }
        }
    }

    /**
     * 把 [queue] 還沒到的時間都提早 [ticks]，演出略過中間一段時使用。
     *
     * - 等待最早提早到 [currentGameTime]，之後的動作照原本的順序接續。
     * - 落在略過那一段裡的聲音不播放，避免略過的聲音同時響起。
     *
     * @param C 實體專屬自訂步驟的資料型別。
     * @param queue 目前待執行的步驟。
     * @param currentGameTime 目前的絕對遊戲時間。
     * @param ticks 提早多少 tick。
     * @return 提早後的新佇列。
     */
    fun <C> broughtForward(queue: List<AnimationStep<C>>, currentGameTime: Long, ticks: Long): List<AnimationStep<C>> = queue.mapNotNull { step ->
        when {
            step is AnimationStep.WaitUntil && step.gameTime > currentGameTime -> step.copy(gameTime = maxOf(currentGameTime, step.gameTime - ticks))

            step is AnimationStep.PlaySound && step.playAtGameTime > currentGameTime ->
                step
                    .copy(playAtGameTime = step.playAtGameTime - ticks, expiresAtGameTime = step.expiresAtGameTime - ticks)
                    .takeIf { it.playAtGameTime >= currentGameTime }

            else -> step
        }
    }

    /**
     * 依 [currentGameTime] 推進 [queue]：到期的 [AnimationStep.PlaySound] 不受結構型 step 阻擋，其他瞬間
     * step（[AnimationStep.Teleport]／[AnimationStep.SetInvisible]／[AnimationStep.Custom]）連續處理到下一個
     * 計時 step 為止。計時 step（[AnimationStep.WaitUntil]／[AnimationStep.PlayMotion]）未到期就停在原地，
     * 等下一次呼叫再檢查。[AnimationStep.WaitUntil]
     * 本身就攜帶絕對到期時間，不需要 [activeStepEndGameTime] 追蹤。[activeStepEndGameTime] 只用來記錄
     * [AnimationStep.PlayMotion] 是不是剛開始（讓呼叫端只在啟動當下同步一次 render 用欄位），存的是
     * 絕對 game time，跨存讀檔正確恢復。
     *
     * @param C 實體專屬自訂步驟的資料型別。
     * @param queue 目前待處理的步驟。
     * @param activeStepEndGameTime 已開始播放之動作的絕對結束時間。沒有進行中的動作時為 null。
     * @param currentGameTime 目前的絕對 game time。
     * @return 套用步驟及剩餘佇列的快照。
     */
    fun <C> tick(
        queue: List<AnimationStep<C>>,
        activeStepEndGameTime: Long?,
        currentGameTime: Long,
    ): AnimationQueueTickResult<C> {
        val dueSounds = queue.filterIsInstance<AnimationStep.PlaySound>()
            .filter { sound -> currentGameTime >= sound.playAtGameTime }
        val futureSounds = queue.filterIsInstance<AnimationStep.PlaySound>()
            .filter { sound -> currentGameTime < sound.playAtGameTime }
        val remaining = ArrayDeque(queue.filterNot { step -> step is AnimationStep.PlaySound })
        var endGameTime = activeStepEndGameTime
        val appliedInstantSteps = mutableListOf<AnimationStep<C>>()
        appliedInstantSteps += dueSounds
        val motionEvents = mutableListOf<AnimationMotionEvent>()

        while (true) {
            val step = remaining.firstOrNull() ?: break
            when (step) {
                is AnimationStep.Teleport, is AnimationStep.SetInvisible, is AnimationStep.Custom -> {
                    appliedInstantSteps += step
                    remaining.removeFirst()
                }

                is AnimationStep.WaitUntil -> {
                    if (currentGameTime < step.gameTime) break
                    remaining.removeFirst()
                }

                is AnimationStep.PlaySound -> error("Scheduled sound cues must be separated before structural queue processing")

                is AnimationStep.PlayMotion -> {
                    val justStarted = endGameTime == null
                    val resolvedEndGameTime = endGameTime ?: (currentGameTime + step.durationTicks)
                    endGameTime = resolvedEndGameTime
                    if (justStarted) motionEvents += AnimationMotionEvent.Started(step)
                    if (currentGameTime < resolvedEndGameTime) break
                    endGameTime = null
                    remaining.removeFirst()
                    motionEvents += AnimationMotionEvent.Completed
                }
            }
        }

        return AnimationQueueTickResult(
            appliedInstantSteps = appliedInstantSteps,
            motionEvents = motionEvents,
            remainingQueue = futureSounds + remaining,
            activeStepEndGameTime = endGameTime,
        )
    }
}
