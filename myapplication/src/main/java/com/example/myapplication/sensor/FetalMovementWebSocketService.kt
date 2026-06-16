package com.example.myapplication.sensor

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.myapplication.R
import com.example.myapplication.presentation.MainActivity
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class FetalMovementWebSocketService : Service() {
    private lateinit var repository: FetalMovementRepository
    private val detector = FetalMovementDetector()
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var webSocket: WebSocket? = null
    private var player: MediaPlayer? = null
    private var destroyed = false

    override fun onCreate() {
        super.onCreate()
        repository = FetalMovementRepository.getInstance(this)
        createChannels()
        startForeground(SERVICE_NOTIFICATION_ID, serviceNotification("센서 연결을 준비하고 있어요."))
        connect()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RECONNECT || webSocket == null) {
            reconnect()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        destroyed = true
        reconnectHandler.removeCallbacksAndMessages(null)
        webSocket?.close(1000, "service destroyed")
        webSocket = null
        player?.release()
        player = null
        client.dispatcher.executorService.shutdown()
        super.onDestroy()
    }

    private fun reconnect() {
        webSocket?.close(1000, "reconnect")
        webSocket = null
        connect()
    }

    private fun connect() {
        val url = repository.state.value.websocketUrl.trim()
        repository.updateWebSocketStatus(
            status = WebSocketConnectionStatus.Connecting,
            detail = "연결 시도 중: $url",
        )
        runCatching {
            val request = Request.Builder().url(url).build()
            webSocket = client.newWebSocket(request, Listener())
            notifyService("ESP32 WebSocket 연결 중: $url")
        }.onFailure {
            val detail = "주소 오류: ${it.javaClass.simpleName} ${it.message.orEmpty()}".trim()
            Log.e(TAG, detail, it)
            repository.updateWebSocketStatus(WebSocketConnectionStatus.Error, detail)
            notifyService("WebSocket 주소를 확인해 주세요.")
        }
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            repository.updateWebSocketStatus(
                status = WebSocketConnectionStatus.Connected,
                detail = "연결 성공: ${response.request.url}",
            )
            notifyService("ESP32 센서값을 실시간 수신 중이에요.")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = parseFrame(text)
            if (frame == null) {
                val preview = text.take(80)
                repository.updateWebSocketStatus(
                    status = WebSocketConnectionStatus.Error,
                    detail = "수신 형식 오류: $preview",
                )
                Log.w(TAG, "Invalid sensor frame: $preview")
                return
            }

            repository.updateWebSocketStatus(
                status = WebSocketConnectionStatus.Receiving,
                detail = "센서 데이터 수신 중, 최대 압력 ${frame.maxPiezo}",
            )
            detector.process(frame)?.let { event ->
                    val message = FetalMovementMessages.randomMessage(
                        context = this@FetalMovementWebSocketService,
                        babyName = repository.state.value.babyName,
                        strength = event.strength,
                    )
                    repository.record(event, message)
                    notifyAndPlay(event)
                }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val responseText = response?.let { " HTTP ${it.code}" }.orEmpty()
            val detail = "연결 실패$responseText: ${t.javaClass.simpleName} ${t.message.orEmpty()}".trim()
            Log.e(TAG, detail, t)
            repository.updateWebSocketStatus(WebSocketConnectionStatus.Error, detail)
            notifyService("센서 연결이 끊어졌어요. 앱을 열면 다시 연결해요.")
            webSocket.cancel()
            this@FetalMovementWebSocketService.webSocket = null
            scheduleReconnect()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            repository.updateWebSocketStatus(
                status = WebSocketConnectionStatus.Disconnected,
                detail = "연결 종료: $code ${reason.ifBlank { "이유 없음" }}",
            )
            notifyService("센서 연결이 종료됐어요.")
        }
    }

    private fun parseFrame(text: String): SensorFrame? = runCatching {
        val json = JSONObject(text)
        val piezo = (0 until FetalMovementDetector.SENSOR_COUNT).map { index ->
            json.optInt("c$index", 0)
        }
        SensorFrame(
            piezo = piezo,
            gyroX = json.optDouble("gyroX", json.optDouble("gx", 0.0)),
            gyroY = json.optDouble("gyroY", json.optDouble("gy", 0.0)),
            gyroZ = json.optDouble("gyroZ", json.optDouble("gz", 0.0)),
        )
    }.getOrNull()

    private fun notifyAndPlay(event: MovementEvent) {
        val state = repository.state.value
        val message = state.latestMovementMessage ?: FetalMovementMessages.randomMessage(
            context = this,
            babyName = state.babyName,
            strength = event.strength,
        )
        showMovementNotification(event, message)
        vibrate(event.strength)
        playSelectedSound(state.selectedSound)
    }

    private fun scheduleReconnect() {
        if (destroyed) return
        reconnectHandler.removeCallbacksAndMessages(null)
        reconnectHandler.postDelayed({ reconnect() }, RECONNECT_DELAY_MILLIS)
    }

    private fun showMovementNotification(event: MovementEvent, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val notification = Notification.Builder(this, MOVEMENT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("태동이 감지됐어요")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setSubText("${event.strength.label} 태동")
            .setContentIntent(mainPendingIntent())
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify(MOVEMENT_NOTIFICATION_ID, notification)
    }

    private fun playSelectedSound(sound: String) {
        val resId = when (sound) {
            "dingdong2" -> R.raw.dingdong2
            "dingdong3" -> R.raw.dingdong3
            "dingdong4" -> R.raw.dingdong4
            "dingdong5" -> R.raw.dingdong5
            else -> R.raw.dingdong1
        }
        runCatching {
            player?.release()
            player = MediaPlayer.create(this, resId).apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setOnCompletionListener {
                    it.release()
                    if (player === it) player = null
                }
                start()
            }
        }
    }

    private fun vibrate(strength: MovementStrength) {
        val effect = when (strength) {
            MovementStrength.Weak -> VibrationEffect.createOneShot(80, 80)
            MovementStrength.Medium -> VibrationEffect.createWaveform(
                longArrayOf(0, 80, 90, 80),
                intArrayOf(0, 80, 0, 80),
                -1,
            )
            MovementStrength.Strong -> VibrationEffect.createOneShot(420, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator.vibrate(effect)
    }

    private fun notifyService(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(SERVICE_NOTIFICATION_ID, serviceNotification(text))
    }

    private fun serviceNotification(text: String): Notification =
        Notification.Builder(this, SERVICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("DingDong 센서 수신")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(mainPendingIntent())
            .build()

    private fun mainPendingIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun createChannels() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(
                SERVICE_CHANNEL_ID,
                "센서 수신",
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                MOVEMENT_CHANNEL_ID,
                "태동 알림",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                enableVibration(false)
            },
        )
    }

    companion object {
        private const val SERVICE_CHANNEL_ID = "dingdong_sensor_service"
        private const val MOVEMENT_CHANNEL_ID = "dingdong_movement_alerts"
        private const val SERVICE_NOTIFICATION_ID = 2001
        private const val MOVEMENT_NOTIFICATION_ID = 2002
        private const val ACTION_RECONNECT = "com.example.myapplication.sensor.RECONNECT"
        private const val TAG = "DingDongWebSocket"
        private const val RECONNECT_DELAY_MILLIS = 2_000L

        fun start(context: Context) {
            val intent = Intent(context, FetalMovementWebSocketService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun reconnect(context: Context) {
            val intent = Intent(context, FetalMovementWebSocketService::class.java)
                .setAction(ACTION_RECONNECT)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
