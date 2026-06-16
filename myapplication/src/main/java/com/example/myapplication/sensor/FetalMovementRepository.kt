package com.example.myapplication.sensor

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

class FetalMovementRepository private constructor(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val preferences: SharedPreferences =
        appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val zoneId: ZoneId = KOREA_ZONE_ID
    private var websocketStatus = WebSocketConnectionStatus.Idle
    private var websocketDetail = "아직 연결을 시도하지 않았어요."
    private var websocketLastUpdatedAtMillis: Long? = null
    private val _state = MutableStateFlow(loadDashboardState())
    val state: StateFlow<MovementDashboardState> = _state.asStateFlow()

    fun record(event: MovementEvent, message: String) {
        val date = event.measuredAtMillis.toLocalDate(zoneId).toString()
        val summaries = readSummaries().toMutableMap()
        val current = summaries[date] ?: StoredSummary()
        summaries[date] = current.copy(
            count = current.count + 1,
            strengthScoreTotal = current.strengthScoreTotal + event.strength.score,
            peakValueTotal = current.peakValueTotal + event.maxPiezo,
            latestAtMillis = event.measuredAtMillis,
            latestStrength = event.strength,
            latestMessage = message,
        )
        writeSummaries(summaries)
        refresh()
    }

    fun updateSelectedSound(sound: String) {
        preferences.edit().putString(KEY_SELECTED_SOUND, sound).apply()
        refresh()
    }

    fun updateWebSocketUrl(url: String) {
        preferences.edit().putString(KEY_WEBSOCKET_URL, url.trim()).apply()
        refresh()
    }

    fun updateWebSocketStatus(
        status: WebSocketConnectionStatus,
        detail: String,
    ) {
        websocketStatus = status
        websocketDetail = detail
        websocketLastUpdatedAtMillis = System.currentTimeMillis()
        refresh()
    }

    fun updateProfile(babyName: String, userName: String, profileText: String) {
        preferences.edit()
            .putString(KEY_BABY_NAME, babyName.ifBlank { DEFAULT_BABY_NAME })
            .putString(KEY_USER_NAME, userName.ifBlank { DEFAULT_USER_NAME })
            .putString(KEY_PROFILE_TEXT, profileText.ifBlank { DEFAULT_PROFILE_TEXT })
            .apply()
        refresh()
    }

    fun refresh() {
        _state.value = loadDashboardState()
    }

    private fun loadDashboardState(): MovementDashboardState {
        val summaries = readSummaries()
        val today = LocalDate.now(zoneId)
        val lastSevenDays = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            summaries[date.toString()]?.toDaily(date) ?: DailyMovementSummary(
                date = date,
                count = 0,
                strengthScoreTotal = 0,
                peakValueTotal = 0,
                latestAtMillis = null,
                latestStrength = null,
                latestMessage = null,
            )
        }
        val todaySummary = lastSevenDays.last()
        return MovementDashboardState(
            today = todaySummary,
            lastSevenDays = lastSevenDays,
            selectedSound = preferences.getString(KEY_SELECTED_SOUND, "dingdong1") ?: "dingdong1",
            babyName = preferences.getString(KEY_BABY_NAME, DEFAULT_BABY_NAME) ?: DEFAULT_BABY_NAME,
            userName = preferences.getString(KEY_USER_NAME, DEFAULT_USER_NAME) ?: DEFAULT_USER_NAME,
            profileText = preferences.getString(KEY_PROFILE_TEXT, DEFAULT_PROFILE_TEXT) ?: DEFAULT_PROFILE_TEXT,
            websocketUrl = loadWebSocketUrl(),
            websocketStatus = websocketStatus,
            websocketDetail = websocketDetail,
            websocketLastUpdatedAtMillis = websocketLastUpdatedAtMillis,
            latestMovementMessage = todaySummary.latestMessage,
        )
    }

    private fun loadWebSocketUrl(): String {
        val saved = preferences.getString(KEY_WEBSOCKET_URL, null)
        return when {
            saved.isNullOrBlank() -> DEFAULT_WEBSOCKET_URL
            saved == OLD_DEFAULT_WEBSOCKET_URL -> DEFAULT_WEBSOCKET_URL
            else -> saved
        }
    }

    private fun readSummaries(): Map<String, StoredSummary> {
        val raw = preferences.getString(KEY_SUMMARIES, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { key ->
                val item = json.getJSONObject(key)
                StoredSummary(
                    count = item.optInt("count"),
                    strengthScoreTotal = item.optInt("strengthScoreTotal"),
                    peakValueTotal = item.optInt(
                        "peakValueTotal",
                        inferPeakValueTotal(
                            count = item.optInt("count"),
                            strengthScoreTotal = item.optInt("strengthScoreTotal"),
                        ),
                    ),
                    latestAtMillis = item.optLong("latestAtMillis").takeIf { it > 0L },
                    latestStrength = item.optString("latestStrength")
                        .takeIf { it.isNotBlank() }
                        ?.let { MovementStrength.valueOf(it) },
                    latestMessage = item.optString("latestMessage").takeIf { it.isNotBlank() },
                )
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeSummaries(summaries: Map<String, StoredSummary>) {
        val today = LocalDate.now(zoneId)
        val keepDates = (0..6).map { today.minusDays(it.toLong()).toString() }.toSet()
        val root = JSONObject()
        summaries.filterKeys { it in keepDates }.forEach { (date, summary) ->
            root.put(
                date,
                JSONObject()
                    .put("count", summary.count)
                    .put("strengthScoreTotal", summary.strengthScoreTotal)
                    .put("peakValueTotal", summary.peakValueTotal)
                    .put("latestAtMillis", summary.latestAtMillis ?: 0L)
                    .put("latestStrength", summary.latestStrength?.name.orEmpty())
                    .put("latestMessage", summary.latestMessage.orEmpty()),
            )
        }
        preferences.edit().putString(KEY_SUMMARIES, root.toString()).apply()
    }

    private data class StoredSummary(
        val count: Int = 0,
        val strengthScoreTotal: Int = 0,
        val peakValueTotal: Int = 0,
        val latestAtMillis: Long? = null,
        val latestStrength: MovementStrength? = null,
        val latestMessage: String? = null,
    ) {
        fun toDaily(date: LocalDate): DailyMovementSummary = DailyMovementSummary(
            date = date,
            count = count,
            strengthScoreTotal = strengthScoreTotal,
            peakValueTotal = peakValueTotal,
            latestAtMillis = latestAtMillis,
            latestStrength = latestStrength,
            latestMessage = latestMessage,
        )
    }

    companion object {
        private const val PREFERENCES_NAME = "dingdong_fetal_movement"
        private const val KEY_SUMMARIES = "daily_summaries"
        private const val KEY_SELECTED_SOUND = "selected_sound"
        private const val KEY_BABY_NAME = "baby_name"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_PROFILE_TEXT = "profile_text"
        private const val KEY_WEBSOCKET_URL = "websocket_url"
        private val KOREA_ZONE_ID: ZoneId = ZoneId.of("Asia/Seoul")
        const val DEFAULT_BABY_NAME = "아기"
        const val DEFAULT_USER_NAME = "가족"
        const val DEFAULT_PROFILE_TEXT = "DingDong Watch 사용자"
        const val DEFAULT_WEBSOCKET_URL = "ws://192.168.4.1:81/"
        private const val OLD_DEFAULT_WEBSOCKET_URL = "ws://192.168.4.1/ws"

        @Volatile
        private var instance: FetalMovementRepository? = null

        fun getInstance(context: Context): FetalMovementRepository =
            instance ?: synchronized(this) {
                instance ?: FetalMovementRepository(context).also { instance = it }
            }

        private fun inferPeakValueTotal(count: Int, strengthScoreTotal: Int): Int {
            if (count <= 0 || strengthScoreTotal <= 0) return 0
            val averageScore = strengthScoreTotal.toDouble() / count.toDouble()
            val inferredAveragePeak = when {
                averageScore >= 2.5 -> 4090
                averageScore >= 1.5 -> 3800
                else -> 3500
            }
            return inferredAveragePeak * count
        }
    }
}
