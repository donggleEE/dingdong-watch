package com.example.myapplication.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

data class AuthUser(
    val email: String,
    val nickname: String,
)

sealed interface AuthResult {
    data class Success(val user: AuthUser) : AuthResult
    data class Error(val message: String) : AuthResult
}

interface AuthRepository {
    fun currentUser(): AuthUser?
    suspend fun signUp(email: String, password: String, nickname: String): AuthResult
    suspend fun signIn(email: String, password: String): AuthResult
    fun signOut()
}

class SharedPreferencesAuthRepository(
    context: Context,
) : AuthRepository {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val preferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun currentUser(): AuthUser? {
        val firebaseUser = auth.currentUser ?: return null
        val email = firebaseUser.email ?: return null
        val cachedNickname = preferences.getString(nicknameKey(email), null)
        return AuthUser(
            email = email,
            nickname = firebaseUser.displayName ?: cachedNickname ?: "가족",
        )
    }

    override suspend fun signUp(email: String, password: String, nickname: String): AuthResult {
        val normalizedEmail = email.trim().lowercase()
        val cleanNickname = nickname.trim()

        validateCredentials(
            email = normalizedEmail,
            password = password,
            nickname = cleanNickname,
            requireNickname = true,
        )?.let { return AuthResult.Error(it) }

        return runCatching {
            val user = auth.createUserWithEmailAndPassword(normalizedEmail, password)
                .await()
                .user ?: return AuthResult.Error("계정을 만들지 못했어요.")

            val profile = UserProfileChangeRequest.Builder()
                .setDisplayName(cleanNickname)
                .build()
            user.updateProfile(profile).await()

            val authUser = AuthUser(email = normalizedEmail, nickname = cleanNickname)
            preferences.edit()
                .putString(nicknameKey(normalizedEmail), cleanNickname)
                .apply()
            firestore.collection(USERS_COLLECTION).document(user.uid)
                .set(
                    mapOf(
                        "email" to normalizedEmail,
                        "nickname" to cleanNickname,
                        "role" to "family",
                    ),
                )
                .await()
            AuthResult.Success(authUser)
        }.getOrElse {
            AuthResult.Error(firebaseErrorMessage(it))
        }
    }

    override suspend fun signIn(email: String, password: String): AuthResult {
        val normalizedEmail = email.trim().lowercase()

        validateCredentials(
            email = normalizedEmail,
            password = password,
            nickname = "",
            requireNickname = false,
        )?.let { return AuthResult.Error(it) }

        return runCatching {
            val authResult = try {
                auth.signInWithEmailAndPassword(normalizedEmail, password).await()
            } catch (error: Throwable) {
                logSignInFailure(error)
                throw error
            }
            val user = authResult.user ?: return AuthResult.Error("계정을 찾지 못했어요.")
            val currentUser = auth.currentUser
            Log.d(
                LOGIN_LOG_TAG,
                "로그인 성공, currentUser uid=${currentUser?.uid}, currentUser email=${currentUser?.email}",
            )

            val cachedNickname = preferences.getString(nicknameKey(normalizedEmail), null)
            val nickname = user.displayName ?: cachedNickname ?: "가족"
            preferences.edit()
                .putString(nicknameKey(normalizedEmail), nickname)
                .apply()
            AuthResult.Success(AuthUser(email = normalizedEmail, nickname = nickname))
        }.getOrElse {
            AuthResult.Error(firebaseErrorMessage(it))
        }
    }

    override fun signOut() {
        auth.signOut()
    }

    private fun logSignInFailure(error: Throwable) {
        Log.e(
            LOGIN_LOG_TAG,
            "로그인 실패, exception=${error::class.java.name}, message=${error.message}",
            error,
        )
    }

    private fun validateCredentials(
        email: String,
        password: String,
        nickname: String,
        requireNickname: Boolean,
    ): String? {
        if (email.isBlank()) return "이메일을 입력해 주세요."
        if (!EMAIL_PATTERN.matches(email)) return "이메일 형식을 확인해 주세요."
        if (password.isBlank()) return "비밀번호를 입력해 주세요."
        if (password.length < MIN_PASSWORD_LENGTH) {
            return "비밀번호는 ${MIN_PASSWORD_LENGTH}자 이상이어야 해요."
        }
        if (requireNickname && nickname.isBlank()) return "닉네임을 입력해 주세요."
        return null
    }

    private fun firebaseErrorMessage(error: Throwable): String {
        val rawMessage = error.message.orEmpty()
        return when {
            "email address is already in use" in rawMessage -> "이미 등록된 이메일이에요."
            "password is invalid" in rawMessage -> "비밀번호를 다시 확인해 주세요."
            "no user record" in rawMessage -> "가입된 계정을 찾지 못했어요."
            "network error" in rawMessage.lowercase() -> "네트워크 연결을 확인해 주세요."
            else -> "계정 처리 중 문제가 생겼어요."
        }
    }

    private fun nicknameKey(email: String): String = "nickname_$email"

    private companion object {
        const val LOGIN_LOG_TAG = "WatchLogin"
        const val PREFERENCES_NAME = "dingdong_auth_firebase"
        const val USERS_COLLECTION = "users"
        const val MIN_PASSWORD_LENGTH = 6
        val EMAIL_PATTERN = Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$", RegexOption.IGNORE_CASE)
    }
}
