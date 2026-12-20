package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * schema v1 每張資料表必須有的欄位，開啟既有檔案時用來確認檔案的結構。
 *
 * 資料表本身由 SQLDelight 的 `.sq` 檔定義；這裡只列出開啟時檢查的名稱。
 */
internal val historySchemaV1Columns: Map<String, List<String>> = mapOf(
    "history_schema_version" to listOf("id", "version"),
    "history_match" to listOf(
        "match_id",
        "table_id",
        "rule_id",
        "dimension_id",
        "status",
        "started_at_epoch_millis",
        "ended_at_epoch_millis",
    ),
    "history_participant" to listOf("match_id", "seat_index", "player_id", "ai_strategy_id", "character_appearance"),
    "history_round" to listOf("match_id", "round_number", "started_at_epoch_millis", "ended_at_epoch_millis"),
    "history_pending_event" to listOf(
        "match_id",
        "sequence",
        "round_number",
        "occurred_at_epoch_millis",
        "payload_version",
        "payload",
    ),
    "history_replay" to listOf("match_id", "format_version", "created_at_epoch_millis", "payload"),
    "history_gap" to listOf("match_id", "first_missing_sequence"),
    "history_recording_stop" to listOf("match_id", "reason"),
    "history_tombstone" to listOf("match_id", "pruned_at_epoch_millis", "reason"),
    "history_terminal" to listOf("match_id", "table_id", "ended_at_epoch_millis", "completed"),
    "history_result_projection" to listOf("match_id", "duration_millis"),
    "history_participant_result" to listOf("match_id", "seat_index", "final_score", "final_rank"),
)
