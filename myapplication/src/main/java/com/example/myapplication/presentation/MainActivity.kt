package com.example.myapplication.presentation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.fontResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.example.myapplication.R
import com.example.myapplication.sensor.DailyMovementSummary
import com.example.myapplication.sensor.FetalMovementRepository
import com.example.myapplication.sensor.FetalMovementWebSocketService
import com.example.myapplication.sensor.MovementDashboardState
import com.example.myapplication.sensor.MovementStrength
import com.example.myapplication.sensor.WebSocketConnectionStatus
import com.example.myapplication.presentation.theme.DingDongWatchTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

private val Coral = Color(0xFFE35F57)
private val Peach = Color(0xFFFFD6C6)
private val PeachSoft = Color(0xFFFFF6F1)
private val WarmBackground = Color(0xFFF8EADC)
private val WarmBorder = Color(0xFFFFC7B7)
private val Ink = Color(0xFF262626)
private val GrayText = Color(0xFF767676)
private val LineBlue = Color(0xFF6D8FD8)
private val BarGreen = Color(0xFF85B996)
private val LabelDark = Color(0xFF292929)
private const val PAGE_ALERT = 0
private const val PAGE_HOME = 1
private const val PAGE_GRAPH = 2
private const val PAGE_ACCOUNT = 3
private const val PAGE_ANIMATION_MILLIS = 360
private val AppFontFamily = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        FetalMovementWebSocketService.start(this)

        setContent {
            WearAlertApp()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permissionGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!permissionGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun WearAlertApp(
    auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    val context = LocalContext.current
    val repository = remember { FetalMovementRepository.getInstance(context) }
    val dashboardState by repository.state.collectAsState()
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    var firebaseBabyName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        repository.refresh()
    }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(currentUser?.uid) {
        val uid = currentUser?.uid
        firebaseBabyName = ""
        if (uid != null) {
            runCatching {
                val snapshot = FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(uid)
                    .get()
                    .await()
                firebaseBabyName = listOf("babyName", "baby_name", "childName", "태명")
                    .firstNotNullOfOrNull { key -> snapshot.getString(key)?.takeIf { it.isNotBlank() } }
                    .orEmpty()
            }
        }
    }

    DingDongWatchTheme {
        AppScaffold {
            if (currentUser == null) {
                SignInScreen(auth = auth)
            } else {
                DashboardPager(
                    email = currentUser?.email.orEmpty(),
                    displayName = currentUser?.displayName.orEmpty(),
                    firebaseBabyName = firebaseBabyName,
                    dashboardState = dashboardState,
                    repository = repository,
                    onSignOut = { auth.signOut() },
                )
            }
        }
    }
}

@Composable
private fun SignInScreen(auth: FirebaseAuth) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("Firebase 계정으로 로그인해 주세요.") }
    var isLoading by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    WarmWatchList {
        item {
            InterfacePanel {
                Image(
                    painter = painterResource(id = R.drawable.logo),
                    contentDescription = "DingDong Watch",
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    contentScale = ContentScale.Fit,
                )
                AppText(
                    text = message,
                    color = GrayText,
                    fontSize = 12,
                    lineHeight = 16,
                    textAlign = TextAlign.Center,
                )
            }
        }
        item {
            WatchTextField(
                value = email,
                onValueChange = { email = it },
                label = "이메일",
                keyboardType = KeyboardType.Email,
            )
        }
        item {
            WatchTextField(
                value = password,
                onValueChange = { password = it },
                label = "비밀번호",
                keyboardType = KeyboardType.Password,
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        item {
            PrimaryActionButton(
                text = if (isLoading) "로그인 중" else "로그인",
                enabled = !isLoading,
                onClick = {
                    coroutineScope.launch {
                        isLoading = true
                        message = "계정을 확인하는 중입니다."
                        runCatching {
                            auth.signInWithEmailAndPassword(email.trim(), password).await()
                        }.onFailure { error ->
                            val authError = error as? FirebaseAuthException
                            message = "로그인 실패: ${authError?.errorCode ?: error.javaClass.simpleName}"
                        }
                        isLoading = false
                    }
                },
            )
        }
    }
}

@Composable
private fun DashboardPager(
    email: String,
    displayName: String,
    firebaseBabyName: String,
    dashboardState: MovementDashboardState,
    repository: FetalMovementRepository,
    onSignOut: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = PAGE_HOME, pageCount = { 4 })
    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var handledMovementAtMillis by remember { mutableStateOf(dashboardState.today.latestAtMillis) }
    var homeRevealRequest by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(dashboardState.today.latestAtMillis) {
        val latestAtMillis = dashboardState.today.latestAtMillis
        if (latestAtMillis != null && latestAtMillis != handledMovementAtMillis) {
            handledMovementAtMillis = latestAtMillis
            pagerState.animateScrollToPage(
                page = PAGE_ALERT,
                animationSpec = tween(durationMillis = PAGE_ANIMATION_MILLIS),
            )
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxWidth()
            .background(WarmBackground)
            .focusRequester(focusRequester)
            .focusable()
            .onRotaryScrollEvent { event ->
                val next = if (event.verticalScrollPixels > 0) {
                    (pagerState.currentPage + 1).coerceAtMost(PAGE_ACCOUNT)
                } else {
                    (pagerState.currentPage - 1).coerceAtLeast(PAGE_ALERT)
                }
                coroutineScope.launch {
                    pagerState.animateScrollToPage(
                        page = next,
                        animationSpec = tween(durationMillis = PAGE_ANIMATION_MILLIS),
                    )
                }
                true
            },
    ) { page ->
        when (page) {
            PAGE_ALERT -> MovementAlertScreen(
                dashboardState = dashboardState,
                onShowMovementInfo = {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(
                            page = PAGE_HOME,
                            animationSpec = tween(durationMillis = PAGE_ANIMATION_MILLIS),
                        )
                        homeRevealRequest += 1
                    }
                },
            )
            PAGE_HOME -> HomeScreen(
                dashboardState = dashboardState,
                repository = repository,
                isActive = pagerState.currentPage == PAGE_HOME,
                revealRequest = homeRevealRequest,
            )
            PAGE_GRAPH -> GraphScreen(dashboardState, isActive = pagerState.currentPage == PAGE_GRAPH)
            else -> AccountScreen(
                email = email,
                displayName = displayName,
                firebaseBabyName = firebaseBabyName,
                dashboardState = dashboardState,
                repository = repository,
                onSignOut = onSignOut,
                isActive = pagerState.currentPage == PAGE_ACCOUNT,
            )
        }
    }
}

@Composable
private fun MovementAlertScreen(
    dashboardState: MovementDashboardState,
    onShowMovementInfo: () -> Unit,
) {
    val today = dashboardState.today
    val babyName = dashboardState.babyName.ifBlank { "아기" }
    val message = today.latestMessage
        ?: dashboardState.latestMovementMessage
        ?: "${babyName}이가 인사해요!"
    WarmWatchList {
        item {
            MovementAlertCard(
                babyName = babyName,
                message = message,
                detectedAtMillis = today.latestAtMillis,
                onShowMovementInfo = onShowMovementInfo,
            )
        }
    }
}

@Composable
private fun HomeScreen(
    dashboardState: MovementDashboardState,
    repository: FetalMovementRepository,
    isActive: Boolean,
    revealRequest: Int = 0,
) {
    val today = dashboardState.today
    WarmWatchList(autoReveal = isActive, revealRequest = revealRequest) {
        item {
            HeroPanel(
                pageLabel = "홈",
                imageResId = R.drawable.fetal_img,
                message = dashboardState.latestMovementMessage,
                babyName = dashboardState.babyName,
            )
        }
        item {
            LatestMovementCard(today)
        }
        item {
            TodayMovementCard(today)
        }
    }
}

@Composable
private fun GraphScreen(
    dashboardState: MovementDashboardState,
    isActive: Boolean,
) {
    WarmWatchList(autoReveal = isActive) {
        item {
            HeroPanel(
                pageLabel = "리포트",
                imageResId = R.drawable.graph,
            )
        }
        item {
            BarGraphCard(
                title = "태동 횟수",
                summaries = dashboardState.lastSevenDays,
                value = { it.count.toFloat() },
                label = { "${it.count}" },
                color = Coral,
                minimumMax = 5f,
            )
        }
        item {
            BarGraphCard(
                title = "평균 세기",
                summaries = dashboardState.lastSevenDays,
                value = { it.averagePeakValue.toFloat() },
                label = { if (it.count == 0) "-" else peakValueLabel(it.averagePeakValue) },
                color = BarGreen,
                minimumMax = 4095f,
                minimumValue = 3500f,
                maximumValue = 4095f,
                guideLineValues = listOf(3800f, 4090f),
            )
        }
    }
}

@Composable
private fun AccountScreen(
    email: String,
    displayName: String,
    firebaseBabyName: String,
    dashboardState: MovementDashboardState,
    repository: FetalMovementRepository,
    onSignOut: () -> Unit,
    isActive: Boolean,
) {
    var babyName by rememberSaveable(dashboardState.babyName) { mutableStateOf(dashboardState.babyName) }
    var userName by rememberSaveable(dashboardState.userName) {
        mutableStateOf(dashboardState.userName.ifBlank { displayName })
    }
    val context = LocalContext.current

    WarmWatchList(autoReveal = isActive) {
        item {
            HeroPanel(
                pageLabel = "MY",
                imageResId = R.drawable.my,
                subtitle = email.ifBlank { "계정 정보 없음" },
            )
        }
        item {
            MyInfoCard(
                babyName = babyName,
                onBabyNameChange = { babyName = it },
                userName = userName,
                onUserNameChange = { userName = it },
                onSave = { repository.updateProfile(babyName, userName, dashboardState.profileText) },
            )
        }
        item {
            SoundSelector(
                selected = dashboardState.selectedSound,
                onSelect = { sound -> repository.updateSelectedSound(sound) },
                compactButtons = true,
            )
        }
        item {
            SecondaryActionButton(
                text = "센서 다시 연결",
                widthFraction = 0.8f,
                heightScale = 0.8f,
                onClick = { FetalMovementWebSocketService.reconnect(context) },
            )
        }
        item {
            SecondaryActionButton(
                text = "로그아웃",
                widthFraction = 0.8f,
                heightScale = 0.8f,
                onClick = onSignOut,
            )
        }
        item {
            AppText(
                text = "ESP32 ${dashboardState.websocketStatus.label} · ${dashboardState.websocketUrl}",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                color = GrayText,
                fontSize = 9,
                lineHeight = 12,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun WebSocketCard(
    dashboardState: MovementDashboardState,
    repository: FetalMovementRepository,
) {
    val context = LocalContext.current
    val websocketUrl = dashboardState.websocketUrl
    var url by rememberSaveable(websocketUrl) { mutableStateOf(websocketUrl) }
    AppCard {
        AppText(text = "ESP32 WebSocket", color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        AppText(
            text = dashboardState.websocketStatus.label,
            modifier = Modifier
                .background(websocketStatusColor(dashboardState.websocketStatus), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = Color.White,
            fontSize = 11,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        AppText(
            text = dashboardState.websocketDetail,
            color = GrayText,
            fontSize = 11,
            lineHeight = 14,
        )
        dashboardState.websocketLastUpdatedAtMillis?.let {
            AppText(
                text = "최근 확인: ${formatMeasuredAt(it)}",
                color = Coral,
                fontSize = 10,
                lineHeight = 13,
            )
        }
        WatchTextField(
            value = url,
            onValueChange = { url = it },
            label = "ws://192.168.4.1:81/",
        )
        PrimaryActionButton(
            text = "주소 저장 후 연결",
            enabled = url.startsWith("ws://") || url.startsWith("wss://"),
            onClick = {
                repository.updateWebSocketUrl(url)
                FetalMovementWebSocketService.reconnect(context)
            },
        )
    }
}

private fun websocketStatusColor(status: WebSocketConnectionStatus): Color = when (status) {
    WebSocketConnectionStatus.Connected,
    WebSocketConnectionStatus.Receiving,
    -> BarGreen
    WebSocketConnectionStatus.Connecting -> LineBlue
    WebSocketConnectionStatus.Idle -> GrayText
    WebSocketConnectionStatus.Disconnected,
    WebSocketConnectionStatus.Error,
    -> Coral
}

@Composable
private fun SoundSelector(
    selected: String,
    onSelect: (String) -> Unit,
    compactButtons: Boolean = false,
) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            previewPlayer?.release()
            previewPlayer = null
        }
    }

    AppCard {
        AppText(text = "알림음", color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        AppText(text = "현재 알림음: $selected", color = GrayText, fontSize = 11, lineHeight = 14)
        SecondaryActionButton(
            text = if (expanded) "선택창 닫기" else "알림음 선택",
            widthFraction = if (compactButtons) 0.8f else 1f,
            heightScale = if (compactButtons) 0.8f else 1f,
            onClick = { expanded = !expanded },
        )
        if (expanded) {
            (1..5).forEach { index ->
                val name = "dingdong$index"
                val isSelected = selected == name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) Color(0xFFF7F7F7) else Color.White, RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            onSelect(name)
                            expanded = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) Coral else Color(0xFFF1F1F1),
                            contentColor = if (isSelected) Color.White else Ink,
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            AppText(
                                text = name,
                                color = if (isSelected) Color.White else Ink,
                                fontSize = 11,
                                lineHeight = 13,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Button(
                        onClick = {
                            previewPlayer?.release()
                            previewPlayer = MediaPlayer.create(context, soundResource(name)).apply {
                                setOnCompletionListener {
                                    it.release()
                                    if (previewPlayer === it) previewPlayer = null
                                }
                                start()
                            }
                        },
                        modifier = Modifier.width(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LabelDark, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            AppText(
                                text = "듣기",
                                color = Color.White,
                                fontSize = 10,
                                lineHeight = 12,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun soundResource(sound: String): Int = when (sound) {
    "dingdong2" -> R.raw.dingdong2
    "dingdong3" -> R.raw.dingdong3
    "dingdong4" -> R.raw.dingdong4
    "dingdong5" -> R.raw.dingdong5
    else -> R.raw.dingdong1
}

@Composable
private fun BarGraphCard(
    title: String,
    summaries: List<DailyMovementSummary>,
    value: (DailyMovementSummary) -> Float,
    label: (DailyMovementSummary) -> String,
    color: Color,
    minimumMax: Float = 1f,
    minimumValue: Float = 0f,
    maximumValue: Float? = null,
    guideLineValues: List<Float> = emptyList(),
) {
    val maxValue = maximumValue
        ?: summaries.maxOfOrNull { value(it) }?.coerceAtLeast(minimumMax)
        ?: minimumMax
    val valueRange = (maxValue - minimumValue).coerceAtLeast(1f)
    val formatter = DateTimeFormatter.ofPattern("M/d")
    AppCard {
        AppText(text = title, color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        Box(
            modifier = Modifier.fillMaxWidth().height(104.dp),
        ) {
            if (guideLineValues.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .offset(y = 10.dp)
                        .align(Alignment.TopCenter),
                ) {
                    guideLineValues.forEach { guideValue ->
                        val y = size.height * (1f - ((guideValue - minimumValue) / valueRange).coerceIn(0f, 1f))
                        drawLine(
                            color = Color(0xFFBDBDBD),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                summaries.forEach { day ->
                    val currentValue = value(day)
                    val ratio = if (day.count == 0) {
                        0f
                    } else {
                        ((currentValue - minimumValue) / valueRange).coerceIn(0f, 1f)
                    }
                    Column(
                        modifier = Modifier.width(20.dp).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        AppText(
                            text = label(day),
                            color = GrayText,
                            fontSize = 8,
                            lineHeight = 10,
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height((60 * ratio).dp)
                                .background(color, RoundedCornerShape(5.dp)),
                        )
                        AppText(
                            text = day.date.format(formatter),
                            color = GrayText,
                            fontSize = 7,
                            lineHeight = 9,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private fun formatMeasuredAt(epochMillis: Long): String {
    val formatter = SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA)
    return formatter.format(Date(epochMillis))
}

private fun formatShortDate(epochMillis: Long): String {
    val formatter = SimpleDateFormat("M/d", Locale.KOREA)
    return formatter.format(Date(epochMillis))
}

private fun formatShortDateTime(epochMillis: Long): String {
    val formatter = SimpleDateFormat("M/d HH:mm", Locale.KOREA)
    return formatter.format(Date(epochMillis))
}

private fun formatShortTime(epochMillis: Long): String {
    val formatter = SimpleDateFormat("HH:mm", Locale.KOREA)
    return formatter.format(Date(epochMillis))
}

private fun peakValueLabel(value: Double): String = value.toInt().coerceIn(3500, 4095).toString()

@Composable
private fun WarmWatchList(
    autoReveal: Boolean = false,
    revealRequest: Int = 0,
    content: androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope.() -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    LaunchedEffect(autoReveal, revealRequest) {
        if (autoReveal) {
            listState.scrollToItem(0)
            delay(160)
            listState.animateScrollToItem(1)
        }
    }
    ScreenScaffold(scrollState = listState) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            Image(
                painter = painterResource(id = R.drawable.stainbackground),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            TransformingLazyColumn(
                contentPadding = contentPadding,
                state = listState,
                content = content,
            )
        }
    }
}

@Composable
private fun HeroPanel(
    pageLabel: String,
    imageResId: Int,
    subtitle: String? = null,
    message: String? = null,
    babyName: String = "",
) {
    InterfacePanel {
        Box(
            modifier = Modifier
                .width(78.dp)
                .height(30.dp)
                .background(LabelDark, RoundedCornerShape(15.dp))
                .offset(y = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            HeroLabelText(
                text = pageLabel,
                modifier = Modifier.graphicsLayer {
                    translationY = -3f
                },
            )
        }
        Image(
            painter = painterResource(id = imageResId),
            contentDescription = pageLabel,
            modifier = Modifier.size(82.dp),
            contentScale = ContentScale.Fit,
        )
        subtitle?.takeIf { it.isNotBlank() }?.let {
            AppText(
                text = it,
                modifier = Modifier.fillMaxWidth(),
                color = GrayText,
                fontSize = 10,
                lineHeight = 12,
                textAlign = TextAlign.Center,
            )
        }
        message?.takeIf { it.isNotBlank() }?.let {
            AppMessageText(
                message = it,
                babyName = babyName,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun InterfacePanel(
    verticalSpacing: Int = 10,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .background(Color.White, RoundedCornerShape(18.dp))
            .border(1.dp, Color.White, RoundedCornerShape(18.dp))
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing.dp),
        content = content,
    )
}

@Composable
private fun DataCard(title: String, meta: String, body: String) {
    AppCard {
        AppText(text = title, color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        AppText(text = meta, color = Coral, fontSize = 11, lineHeight = 14)
        AppText(text = body, color = GrayText, fontSize = 12, lineHeight = 16)
    }
}

@Composable
private fun MovementAlertCard(
    babyName: String,
    message: String,
    detectedAtMillis: Long?,
    onShowMovementInfo: () -> Unit,
) {
    InterfacePanel(
        verticalSpacing = 6,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.fetal_img),
            contentDescription = "태동 알림",
            modifier = Modifier.size(58.dp),
            contentScale = ContentScale.Fit,
        )
        AppText(
            text = "태동 알림",
            modifier = Modifier
                .background(Peach, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            color = Coral,
            fontSize = 11,
            lineHeight = 13,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        AppMessageText(
            message = message,
            babyName = babyName,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            fontSize = 17,
            lineHeight = 21,
        )
        AppText(
            text = "${babyName}의 태동 소식이 도착했어요.",
            color = GrayText,
            fontSize = 10,
            lineHeight = 12,
            textAlign = TextAlign.Center,
        )
        PrimaryActionButton(
            text = "태동 정보 보기",
            enabled = detectedAtMillis != null,
            heightScale = 0.75f,
            onClick = onShowMovementInfo,
        )
    }
}

@Composable
private fun LatestMovementCard(summary: DailyMovementSummary) {
    AppCard {
        AppText(text = "최근 태동", color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        AppText(
            text = summary.latestAtMillis?.let { formatShortDate(it) } ?: "아직 기록이 없어요.",
            color = GrayText,
            fontSize = 10,
            lineHeight = 12,
            fontWeight = FontWeight.Normal,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetricChip(
                label = "세기",
                value = summary.latestStrength?.label ?: "-",
                width = 74,
                valueFontSize = 15,
                valueLineHeight = 17,
            )
            MetricChip(
                label = "시간",
                value = summary.latestAtMillis?.let { formatShortTime(it) } ?: "-",
                width = 74,
                valueFontSize = 12,
                valueLineHeight = 14,
            )
        }
    }
}

@Composable
private fun TodayMovementCard(summary: DailyMovementSummary) {
    AppCard {
        AppText(text = "오늘의 태동", color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetricChip(label = "총 기록", value = "${summary.count}회")
            MetricChip(label = "평균", value = summary.averageStrength?.label ?: "-")
        }
        summary.latestMessage?.takeIf { it.isNotBlank() }?.let {
            AppText(
                text = it,
                color = GrayText,
                fontSize = 11,
                lineHeight = 15,
            )
        }
    }
}

@Composable
private fun MyInfoCard(
    babyName: String,
    onBabyNameChange: (String) -> Unit,
    userName: String,
    onUserNameChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    AppCard {
        AppText(text = "내 정보", color = Ink, fontSize = 15, fontWeight = FontWeight.Bold)
        InputLabel("태명")
        WatchTextField(
            value = babyName,
            onValueChange = onBabyNameChange,
            label = "태명 변경",
        )
        InputLabel("사용자명")
        WatchTextField(
            value = userName,
            onValueChange = onUserNameChange,
            label = "사용자명 설정",
        )
        PrimaryActionButton(
            text = "내 정보 저장",
            enabled = true,
            widthFraction = 0.8f,
            heightScale = 0.8f,
            onClick = onSave,
        )
    }
}

@Composable
private fun MetricChip(
    label: String,
    value: String,
    width: Int = 68,
    valueFontSize: Int = 16,
    valueLineHeight: Int = 18,
) {
    Column(
        modifier = Modifier
            .width(width.dp)
            .background(Color(0xFFF7F7F7), RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        AppText(text = label, color = GrayText, fontSize = 9, lineHeight = 11)
        AppText(
            text = value,
            color = Ink,
            fontSize = valueFontSize,
            lineHeight = valueLineHeight,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InputLabel(text: String) {
    AppText(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp),
        color = GrayText,
        fontSize = 10,
        lineHeight = 12,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Start,
    )
}

@Composable
private fun AppCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, Color.White, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        content = content,
    )
}

@Composable
private fun AppText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color,
    fontSize: Int,
    lineHeight: Int = fontSize + 3,
    fontWeight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize.sp,
        lineHeight = lineHeight.sp,
        fontWeight = fontWeight,
        fontFamily = AppFontFamily,
        textAlign = textAlign,
    )
}

@Composable
private fun HeroLabelText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        color = Color.White,
        fontSize = 12.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = AppFontFamily,
        textAlign = TextAlign.Center,
        style = TextStyle(
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
    )
}

@Composable
private fun AppMessageText(
    message: String,
    babyName: String,
    modifier: Modifier = Modifier,
    fontSize: Int = 12,
    lineHeight: Int = 16,
) {
    val cleanBabyName = babyName.ifBlank { "아기" }
    val start = message.indexOf(cleanBabyName)
    val annotated = buildAnnotatedString {
        if (start < 0) {
            append(message)
        } else {
            append(message.take(start))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontFamily = AppFontFamily)) {
                append(cleanBabyName)
            }
            append(message.drop(start + cleanBabyName.length))
        }
    }
    Text(
        text = annotated,
        modifier = modifier,
        color = Ink,
        fontSize = fontSize.sp,
        lineHeight = lineHeight.sp,
        fontFamily = AppFontFamily,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun WatchTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .border(1.dp, WarmBorder, RoundedCornerShape(10.dp))
            .background(Color.White, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        textStyle = TextStyle(
            color = Ink,
            fontSize = 13.sp,
            fontFamily = AppFontFamily,
            textAlign = TextAlign.Center,
        ),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        decorationBox = { innerTextField ->
            if (value.isBlank()) {
                AppText(
                    text = label,
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF9A918E),
                    fontSize = 13,
                    textAlign = TextAlign.Center,
                )
            }
            innerTextField()
        },
    )
}

@Composable
private fun PrimaryActionButton(
    text: String,
    enabled: Boolean,
    widthFraction: Float = 1f,
    heightScale: Float = 1f,
    onClick: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF2A2624),
                contentColor = Color.White,
                disabledContainerColor = Color(0xFFBDB2AC),
                disabledContentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = (10f * heightScale).dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                AppText(
                    text = text,
                    color = Color.White,
                    fontSize = 13,
                    lineHeight = 15,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SecondaryActionButton(
    text: String,
    widthFraction: Float = 1f,
    heightScale: Float = 1f,
    onClick: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Button(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LabelDark, contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = (8f * heightScale).dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                AppText(
                    text = text,
                    color = Color.White,
                    fontSize = 12,
                    lineHeight = 14,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Preview
@Composable
private fun WatchAlertPreview() {
    DingDongWatchTheme {
        WarmWatchList {
            item {
                HeroPanel(
                    pageLabel = "홈",
                    imageResId = R.drawable.fetal_img,
                )
            }
            item {
                DataCard(
                    title = "오늘의 태동",
                    meta = "총 3회",
                    body = "평균 세기: 중",
                )
            }
        }
    }
}
