package com.os11.app.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Goals (objectives and key results), the desktop's OKR model (migration 0018 there). Tables and column names match
 * the desktop so a future import or sync can map them one to one. Dates are local `YYYY-MM-DD`.
 * Sync scope: device-local in v1.1 (ADR-A15 decision 2, ADR-A17).
 */
@Entity(
    tableName = "objectives",
    foreignKeys = [
        ForeignKey(
            entity = AreaEntity::class,
            parentColumns = ["id"],
            childColumns = ["area_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(name = "idx_objectives_status", value = ["status"]),
        Index(name = "idx_objectives_area", value = ["area_id"]),
    ],
)
data class ObjectiveEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "area_id")
    val areaId: String? = null,
    /** `quarter` or `custom`. */
    @ColumnInfo(name = "period_kind", defaultValue = "quarter")
    val periodKind: String = "quarter",
    @ColumnInfo(name = "period_start")
    val periodStart: String,
    /** Inclusive. */
    @ColumnInfo(name = "period_end")
    val periodEnd: String,
    /** `daily`, `weekly`, `biweekly` or `monthly`. */
    @ColumnInfo(name = "cadence", defaultValue = "weekly")
    val cadence: String = "weekly",
    /** `active`, `paused`, `completed` or `archived`. */
    @ColumnInfo(name = "status", defaultValue = "active")
    val status: String = "active",
    @ColumnInfo(name = "completed_at")
    val completedAt: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
)

@Entity(
    tableName = "key_results",
    foreignKeys = [
        ForeignKey(
            entity = ObjectiveEntity::class,
            parentColumns = ["id"],
            childColumns = ["objective_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(name = "idx_key_results_objective", value = ["objective_id"])],
)
data class KeyResultEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "objective_id")
    val objectiveId: String,
    @ColumnInfo(name = "title")
    val title: String,
    /** `metric`, `work` or `habit`. */
    @ColumnInfo(name = "kind")
    val kind: String,
    /** Display only: `L`, `ms`, `%`. */
    @ColumnInfo(name = "unit")
    val unit: String? = null,
    /** Metric only. */
    @ColumnInfo(name = "start_value", defaultValue = "0")
    val startValue: Double = 0.0,
    /** Metric: the target number. Habit: days per week (1 to 7). Work: unused. */
    @ColumnInfo(name = "target_value", defaultValue = "0")
    val targetValue: Double = 0.0,
    /** Metric only: a copy of the latest check-in value. */
    @ColumnInfo(name = "current_value", defaultValue = "0")
    val currentValue: Double = 0.0,
    /** Latest check-in status (`on_track`, `at_risk`, `off_track`); null before the first check-in. */
    @ColumnInfo(name = "status")
    val status: String? = null,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Double = 0.0,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
)

@Entity(
    tableName = "kr_check_ins",
    foreignKeys = [
        ForeignKey(
            entity = KeyResultEntity::class,
            parentColumns = ["id"],
            childColumns = ["key_result_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(name = "idx_kr_check_ins_kr_date", value = ["key_result_id", "checked_in_on"])],
)
data class KrCheckInEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "key_result_id")
    val keyResultId: String,
    @ColumnInfo(name = "checked_in_on")
    val checkedInOn: String,
    /** Metric: the number entered. Null for work and habit key results. */
    @ColumnInfo(name = "value")
    val value: Double? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
)

@Entity(
    tableName = "kr_habit_logs",
    primaryKeys = ["key_result_id", "log_date"],
    foreignKeys = [
        ForeignKey(
            entity = KeyResultEntity::class,
            parentColumns = ["id"],
            childColumns = ["key_result_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class KrHabitLogEntity(
    @ColumnInfo(name = "key_result_id")
    val keyResultId: String,
    @ColumnInfo(name = "log_date")
    val logDate: String,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
)
