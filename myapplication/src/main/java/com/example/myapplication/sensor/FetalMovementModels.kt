package com.example.myapplication.sensor

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class MovementStrength(
    val label: String,
    val score: Int,
) {
    Weak("약", 1),
    Medium("중", 2),
    Strong("강", 3);

    companion object {
        fun fromPiezo(value: Int): MovementStrength = when {
            value >= 4090 -> Strong
            value >= 3800 -> Medium
            else -> Weak
        }

        fun fromAverage(score: Double): MovementStrength = when {
            score >= 2.5 -> Strong
            score >= 1.5 -> Medium
            else -> Weak
        }
    }
}

data class SensorFrame(
    val piezo: List<Int>,
    val gyroX: Double,
    val gyroY: Double,
    val gyroZ: Double,
    val measuredAtMillis: Long = System.currentTimeMillis(),
) {
    val isUserMoving: Boolean =
        gyroX <= -245.0 || gyroX >= 245.0 ||
            gyroY <= -245.0 || gyroY >= 245.0 ||
            gyroZ <= -245.0 || gyroZ >= 245.0

    val maxPiezo: Int = piezo.maxOrNull() ?: 0
}

data class MovementEvent(
    val measuredAtMillis: Long,
    val strength: MovementStrength,
    val maxPiezo: Int,
    val detectedWhileMoving: Boolean,
)

data class DailyMovementSummary(
    val date: LocalDate,
    val count: Int,
    val strengthScoreTotal: Int,
    val peakValueTotal: Int,
    val latestAtMillis: Long?,
    val latestStrength: MovementStrength?,
    val latestMessage: String?,
) {
    val averageStrengthScore: Double =
        if (count == 0) 0.0 else strengthScoreTotal.toDouble() / count.toDouble()

    val averageStrength: MovementStrength? =
        if (count == 0) null else MovementStrength.fromAverage(averageStrengthScore)

    val averagePeakValue: Double =
        if (count == 0) 0.0 else peakValueTotal.toDouble() / count.toDouble()
}

data class MovementDashboardState(
    val today: DailyMovementSummary,
    val lastSevenDays: List<DailyMovementSummary>,
    val selectedSound: String,
    val babyName: String,
    val userName: String,
    val profileText: String,
    val websocketUrl: String,
    val websocketStatus: WebSocketConnectionStatus,
    val websocketDetail: String,
    val websocketLastUpdatedAtMillis: Long?,
    val latestMovementMessage: String?,
)

enum class WebSocketConnectionStatus(
    val label: String,
) {
    Idle("대기"),
    Connecting("연결 중"),
    Connected("연결됨"),
    Receiving("수신 중"),
    Disconnected("끊김"),
    Error("오류"),
}

fun Long.toLocalDate(zoneId: ZoneId = ZoneId.of("Asia/Seoul")): LocalDate =
    Instant.ofEpochMilli(this).atZone(zoneId).toLocalDate()
