package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** 開始替換檔案後，等待到下次重試會超過這段時間時就放棄。 */
internal val FILE_REPLACEMENT_RETRY_LIMIT: Duration = 100.milliseconds

/** 替換檔案每次重試前的等待時間。 */
internal val FILE_REPLACEMENT_RETRY_DELAY: Duration = 5.milliseconds

/**
 * 以寫完的暫存檔原子替換目標檔案。檔案暫時被其他程式開著而遭拒時，稍候再試。
 *
 * - Windows 在其他程式（例如防毒軟體或搜尋索引）開著檔案時拒絕替換，通常幾毫秒內就會恢復。
 * - 只重試存取遭拒（[AccessDeniedException]）與作業系統沒有回報更具體型別的錯誤（[FileSystemException] 本身），
 *   其他錯誤直接往外傳。無法分辨檔案是暫時被占用還是沒有權限，所以沒有權限時也會重試到期限為止。
 * - 會占用呼叫端的執行緒。下次重試會超過 [FILE_REPLACEMENT_RETRY_LIMIT] 時放棄，傳出最後一次的錯誤。
 *
 * @param temporary 已寫完並關閉的暫存檔，與目標在同一個資料夾。
 * @param target 要替換的檔案。
 * @param move 執行一次原子替換，依序傳入暫存檔與目標。
 * @param timeSource 判斷重試期限的時鐘。
 * @param pause 等待指定的時間。
 * @throws FileSystemException 到期限仍遭拒，或發生不重試的檔案錯誤。
 */
internal fun replaceFileAtomically(
    temporary: Path,
    target: Path,
    move: (Path, Path) -> Unit = ::moveAtomically,
    timeSource: TimeSource = TimeSource.Monotonic,
    pause: (Duration) -> Unit = { duration -> Thread.sleep(duration.inWholeMilliseconds) },
) {
    val started = timeSource.markNow()
    while (true) {
        try {
            return move(temporary, target)
        } catch (exception: FileSystemException) {
            if (!exception.mayBeTemporary() || started.elapsedNow() + FILE_REPLACEMENT_RETRY_DELAY > FILE_REPLACEMENT_RETRY_LIMIT) throw exception
        }
        pause(FILE_REPLACEMENT_RETRY_DELAY)
    }
}

/**
 * 嘗試一次原子替換。
 *
 * @param temporary 已寫完並關閉的暫存檔。
 * @param target 要替換的檔案。
 */
internal fun moveAtomically(temporary: Path, target: Path) {
    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

/** 這個錯誤是否可能只是檔案暫時被其他程式開著。 */
private fun FileSystemException.mayBeTemporary(): Boolean = this is AccessDeniedException || javaClass == FileSystemException::class.java
