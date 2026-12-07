package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

/**
 * 把收包連線的工作排到主執行緒，執行時只在目前連線仍是 [connection] 時進行。
 *
 * - 工作排入後玩家換了連線（重新登入、換伺服器）時，舊連線的工作在執行時被丟棄，不會改到新連線的資料。
 * - 以物件身分比對連線。
 *
 * @param C 連線型別。
 * @param connection 收包的連線。
 * @param execute 把工作排到主執行緒。
 * @param currentConnection 在主執行緒上讀取目前的連線，沒有連線時為 null。
 * @param work 連線仍有效時執行的工作。
 */
internal fun <C : Any> executeForConnection(connection: C, execute: (Runnable) -> Unit, currentConnection: () -> C?, work: () -> Unit) {
    execute(Runnable { if (currentConnection() === connection) work() })
}
