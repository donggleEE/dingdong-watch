package com.example.myapplication.sensor

import android.content.Context
import com.example.myapplication.R
import java.time.LocalTime
import kotlin.random.Random

object FetalMovementMessages {
    fun randomMessage(
        context: Context,
        babyName: String,
        strength: MovementStrength,
        time: LocalTime = LocalTime.now(),
    ): String {
        val period = when (time.hour) {
            in 6..10 -> "아침"
            in 11..16 -> "점심"
            in 17..22 -> "저녁"
            else -> "새벽"
        }
        val templates = rawMessages(context, period, strength)
            .ifEmpty { messageMap.getValue(period).getValue(strength) }
        return templates.random(Random.Default).replace("(태명)", babyName.ifBlank { "아기" })
    }

    private fun rawMessages(
        context: Context,
        period: String,
        strength: MovementStrength,
    ): List<String> = runCatching {
        val targetStrength = when (strength) {
            MovementStrength.Weak -> "약"
            MovementStrength.Medium -> "보통"
            MovementStrength.Strong -> "강"
        }
        var currentPeriod = ""
        var currentStrength = ""
        context.resources.openRawResource(R.raw.movement_alert_messages)
            .bufferedReader(Charsets.UTF_8)
            .useLines { lines ->
                lines.map { it.trim() }
                    .mapNotNull { line ->
                        if (line.contains("아침 시간대")) currentPeriod = "아침"
                        if (line.contains("점심 시간대") || line.contains("오후 시간대")) currentPeriod = "점심"
                        if (line.contains("저녁 시간대")) currentPeriod = "저녁"
                        if (line.contains("새벽 시간대") || line.contains("밤 시간대")) currentPeriod = "새벽"
                        if (line.contains("약한 태동")) currentStrength = "약"
                        if (line.contains("보통 태동")) currentStrength = "보통"
                        if (line.contains("강한 태동")) currentStrength = "강"
                        if (
                            currentPeriod == period &&
                            currentStrength == targetStrength &&
                            line.contains("(태명)")
                        ) {
                            line
                        } else {
                            null
                        }
                    }
                    .toList()
            }
    }.getOrDefault(emptyList())

    private val messageMap: Map<String, Map<MovementStrength, List<String>>> = mapOf(
        "아침" to mapOf(
            MovementStrength.Weak to listOf(
                "좋은 아침이에요! (태명)이가 살며시 인사를 건네네요.",
                "아침 햇살처럼 부드럽게, (태명)이가 깨어나고 있어요.",
                "따스한 아침, (태명)이가 보내는 작은 신호예요.",
                "부드러운 아침 바람처럼 (태명)이의 작은 움직임이에요.",
            ),
            MovementStrength.Medium to listOf(
                "상쾌한 아침이에요! (태명)이가 기지개를 켜고 있어요.",
                "아침 공기처럼 상큼하게 (태명)이가 움직여요.",
                "건강한 아침! (태명)이가 하루를 시작해요.",
                "아침 산책하듯 (태명)이가 편안하게 움직여요.",
            ),
            MovementStrength.Strong to listOf(
                "활기찬 아침이에요! (태명)이가 힘차게 발차기를 해요.",
                "에너지 넘치는 (태명)이의 아침 인사가 도착했어요!",
                "아침 햇살만큼 밝은 (태명)이의 힘찬 움직임이에요.",
                "모닝 챔피언! (태명)이의 활기찬 움직임이 시작됐어요.",
            ),
        ),
        "점심" to mapOf(
            MovementStrength.Weak to listOf(
                "점심시간이에요! (태명)이가 살짝살짝 꿈틀대고 있어요.",
                "따뜻한 오후, (태명)이가 나른하게 움직여요.",
                "점심 후 (태명)이의 소소한 스트레칭 시간이에요.",
                "오후 산들바람처럼 (태명)이가 부드럽게 활동해요.",
            ),
            MovementStrength.Medium to listOf(
                "맛있는 점심시간! (태명)이도 함께 즐기고 있나 봐요.",
                "점심 식사 후 (태명)이가 기분 좋게 놀고 있어요.",
                "활동적인 오후, (태명)이가 신나게 움직여요.",
                "오후의 활기, (태명)이가 리듬감 있게 움직여요.",
            ),
            MovementStrength.Strong to listOf(
                "점심 에너지 충전 완료! (태명)이가 신나게 움직이고 있어요.",
                "오후의 열정! (태명)이가 활발하게 움직이고 있어요.",
                "한낮의 태양처럼 뜨거운 (태명)이의 움직임이에요.",
                "점심 에너지 폭발! (태명)이의 다이내믹한 움직임이에요.",
            ),
        ),
        "저녁" to mapOf(
            MovementStrength.Weak to listOf(
                "평화로운 저녁이에요. (태명)이가 고요히 숨쉬고 있어요.",
                "저녁 노을처럼 부드럽게 (태명)이가 움직여요.",
                "하루를 마무리하는 (태명)이의 잔잔한 인사예요.",
                "조용한 저녁 시간, (태명)이의 작은 움직임이 느껴져요.",
            ),
            MovementStrength.Medium to listOf(
                "저녁 식사 시간! (태명)이도 같이 맛보고 있나 봐요.",
                "황혼 무렵, (태명)이가 편안하게 움직이고 있어요.",
                "하루의 마무리, (태명)이가 건강하게 움직여요.",
                "저녁 음악처럼 (태명)이가 리듬감 있게 놀아요.",
            ),
            MovementStrength.Strong to listOf(
                "저녁 파티 타임! (태명)이가 흥겹게 움직이고 있어요.",
                "하루 마지막 에너지 방출! (태명)이가 힘차게 움직여요.",
                "밤을 앞둔 (태명)이의 활발한 활동 타임이에요.",
                "일몰 에너지 폭발! (태명)이의 다이내믹한 움직임이에요.",
            ),
        ),
        "새벽" to mapOf(
            MovementStrength.Weak to listOf(
                "고요한 새벽이에요. (태명)이가 살며시 꿈꾸고 있나 봐요.",
                "새벽 별빛처럼 은은하게 (태명)이가 움직여요.",
                "달빛 아래 (태명)이가 평온하게 쉬고 있어요.",
                "조용한 밤공기처럼 (태명)이가 맑게 숨쉬어요.",
            ),
            MovementStrength.Medium to listOf(
                "새벽 시간이에요. (태명)이가 꿈속에서 놀고 있나 봐요.",
                "새벽 공기 속에서 (태명)이가 기지개를 켜요.",
                "달님이 지켜보는 가운데 (태명)이가 활동 중이에요.",
                "밤의 리듬에 맞춰 (태명)이가 편안히 놀아요.",
            ),
            MovementStrength.Strong to listOf(
                "새벽 깜짝 파티! (태명)이가 힘차게 움직이고 있어요.",
                "밤의 에너지! (태명)이가 활발하게 야간 운동해요.",
                "새벽 서프라이즈! (태명)이가 열정적으로 활동해요.",
                "밤하늘 쇼타임! (태명)이의 대단한 움직임이에요.",
            ),
        ),
    )
}
