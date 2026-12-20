package com.marketai.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent { MarketAiApp() }
    }
}

private object Palette {
    val Accent = Color(0xFF51D6D0)
    val AccentSoft = Color(0x3351D6D0)
    val Secondary = Color(0xFF8B9CFF)
    val Background = Color(0xFF080D19)
    val Surface = Color(0xFF111A2B)
    val SurfaceCard = Color(0xEE111A2B)
    val SurfaceElevated = Color(0xFF1B2940)
    val GradientTop = Color(0xFF20234C)
    val GradientMid = Color(0xFF10172A)
    val TextMuted = Color(0xFFB7C1D4)
    val TextFaint = Color(0xFF7F8CA5)
    val Success = Color(0xFF8FE8DE)
    val Error = Color(0xFFFF8A80)
}

private object SecureSession {
    private const val PREFS = "market_ai_secure_session"
    private const val TOKEN = "encrypted_token"
    private const val IV = "token_iv"
    private const val KEY_ALIAS = "market_ai_session_key"

    private fun getKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        generator.init(spec)
        return generator.generateKey()
    }

    /** Returns false when the session could not be persisted; the app keeps working in memory. */
    fun save(context: Context, token: String): Boolean {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))

            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
            true
        } catch (error: Exception) {
            clear(context)
            false
        }
    }

    fun read(context: Context): String? {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val encryptedText = prefs.getString(TOKEN, null) ?: return null
            val ivText = prefs.getString(IV, null) ?: return null

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getKey(),
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
            )
            String(
                cipher.doFinal(Base64.decode(encryptedText, Base64.NO_WRAP)),
                Charsets.UTF_8
            )
        } catch (error: Exception) {
            clear(context)
            null
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(TOKEN)
            .remove(IV)
            .apply()
    }
}

/** [message] holds the server's own detail text; the UI maps [statusCode] to a localized message. */
private class ApiException(
    val statusCode: Int,
    message: String
) : IOException(message)

private object MarketAiApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun request(
        path: String,
        method: String = "GET",
        token: String? = null,
        payload: JSONObject? = null
    ): String {
        // Only safe (read) requests are retried. This helps when a free-tier server is waking up.
        val maxAttempts = if (method.equals("GET", ignoreCase = true)) 2 else 1
        var lastError: IOException? = null

        for (attempt in 1..maxAttempts) {
            try {
                return execute(path, method, token, payload)
            } catch (error: ApiException) {
                if (attempt < maxAttempts && error.statusCode in 502..504) {
                    lastError = error
                    delay(2500)
                } else {
                    throw error
                }
            } catch (error: SocketTimeoutException) {
                throw error
            } catch (error: IOException) {
                lastError = error
                if (attempt < maxAttempts) delay(1500)
            }
        }
        throw lastError ?: IOException("Request failed")
    }

    private suspend fun execute(
        path: String,
        method: String,
        token: String?,
        payload: JSONObject?
    ): String = withContext(Dispatchers.IO) {
        val base = BuildConfig.API_BASE_URL.trim().trimEnd('/')
        if (base.isBlank()) throw IOException("API base URL is not configured")

        val builder = Request.Builder()
            .url("$base$path")
            .header("Accept", "application/json")

        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }

        when (method.uppercase()) {
            "POST" -> builder.post(
                (payload ?: JSONObject()).toString().toRequestBody(jsonType)
            )
            "PATCH" -> builder.patch(
                (payload ?: JSONObject()).toString().toRequestBody(jsonType)
            )
            else -> builder.get()
        }

        client.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                val detail = try {
                    val json = JSONObject(body)
                    json.optString("detail").ifBlank { json.optString("message") }
                } catch (error: JSONException) {
                    ""
                }
                throw ApiException(response.code, detail)
            }
            body
        }
    }
}

private data class BusinessItem(
    val id: String,
    val name: String,
    val industry: String,
    val country: String
)

private fun JSONObject.firstString(vararg keys: String): String {
    for (key in keys) {
        val value = optString(key, "").trim()
        if (value.isNotBlank() && value != "null") return value
    }
    return ""
}

private fun parseBusinesses(raw: String): List<BusinessItem> {
    val trimmed = raw.trim()
    val array = try {
        when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val json = JSONObject(trimmed)
                json.optJSONArray("items")
                    ?: json.optJSONArray("results")
                    ?: json.optJSONArray("businesses")
                    ?: json.optJSONArray("data")
                    ?: json.optJSONObject("data")?.optJSONArray("items")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }
    } catch (error: JSONException) {
        JSONArray()
    }

    val result = mutableListOf<BusinessItem>()
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val id = when (val value = item.opt("id")) {
            is String -> value
            is Number -> value.toString()
            else -> item.optString("business_id", "")
        }.trim()
        val name = item.firstString("name", "business_name", "title")
        if (id.isNotBlank() && name.isNotBlank()) {
            result.add(
                BusinessItem(
                    id,
                    name,
                    item.firstString("industry", "category"),
                    item.firstString("country", "location")
                )
            )
        }
    }
    return result
}

private fun extractGeneratedText(raw: String): String {
    return try {
        val root = JSONObject(raw)
        val data = root.optJSONObject("data") ?: root
        data.firstString(
            "content",
            "generated_content",
            "text",
            "output",
            "result",
            "message"
        ).ifBlank {
            root.firstString("content", "text", "output", "message")
        }
    } catch (error: JSONException) {
        raw.trim()
    }
}

@Composable
fun MarketAiApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var language by rememberSaveable { mutableStateOf("ar") }
    val isArabic = language == "ar"
    fun tr(ar: String, en: String): String = if (isArabic) ar else en

    fun describeError(error: Throwable, fallbackAr: String, fallbackEn: String): String {
        val fallback = tr(fallbackAr, fallbackEn)
        return when (error) {
            is ApiException -> when (error.statusCode) {
                401 -> tr(
                    "بيانات الدخول غير صحيحة أو انتهت الجلسة.",
                    "Incorrect credentials or your session expired."
                )
                403 -> tr(
                    "ليس لديك صلاحية لتنفيذ هذا الطلب.",
                    "You do not have permission to do this."
                )
                409 -> tr(
                    "هذا الحساب أو العنصر موجود مسبقاً.",
                    "This account or item already exists."
                )
                422 -> tr(
                    "تحقق من البيانات المدخلة وحاول مجدداً.",
                    "Check the entered data and try again."
                )
                429 -> tr(
                    "طلبات كثيرة. انتظر قليلاً ثم حاول مجدداً.",
                    "Too many requests. Please wait a moment and try again."
                )
                503 -> tr(
                    "الخدمة غير متاحة حالياً. قد تحتاج إعدادات الخادم.",
                    "The service is unavailable right now. Server setup may be required."
                )
                in 500..599 -> tr(
                    "الخادم يواجه مشكلة مؤقتة. حاول بعد قليل.",
                    "The server is having a temporary problem. Try again shortly."
                )
                else -> error.message?.takeIf { it.isNotBlank() } ?: fallback
            }
            is UnknownHostException, is ConnectException -> tr(
                "تعذر الوصول إلى الخادم. تحقق من اتصال الإنترنت.",
                "Could not reach the server. Check your internet connection."
            )
            is SocketTimeoutException -> tr(
                "انتهت مهلة الاتصال. قد يحتاج الخادم لحظات ليستيقظ، حاول مجدداً.",
                "The connection timed out. The server may be waking up; try again."
            )
            is SSLException -> tr(
                "تعذر إنشاء اتصال آمن بالخادم.",
                "Could not establish a secure connection to the server."
            )
            is JSONException -> tr(
                "استجابة غير متوقعة من الخادم.",
                "Unexpected response from the server."
            )
            else -> error.message?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides
            if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Palette.Accent,
                onPrimary = Color(0xFF00201F),
                secondary = Palette.Secondary,
                background = Palette.Background,
                onBackground = Color.White,
                surface = Palette.Surface,
                onSurface = Color.White
            )
        ) {
            var mode by rememberSaveable { mutableStateOf("login") }
            var token by remember { mutableStateOf(SecureSession.read(context).orEmpty()) }
            var userName by rememberSaveable { mutableStateOf("") }
            var email by rememberSaveable { mutableStateOf("") }
            var fullName by rememberSaveable { mutableStateOf("") }
            // The password is deliberately kept out of saved instance state.
            var password by remember { mutableStateOf("") }
            var passwordVisible by remember { mutableStateOf(false) }

            var businessName by rememberSaveable { mutableStateOf("") }
            var industry by rememberSaveable { mutableStateOf("") }
            var country by rememberSaveable { mutableStateOf("") }
            var objective by rememberSaveable { mutableStateOf("") }
            var selectedBusiness by rememberSaveable { mutableStateOf("") }

            var output by rememberSaveable { mutableStateOf("") }
            var message by remember { mutableStateOf("") }
            var messageIsError by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var workspaceLoading by remember { mutableStateOf(false) }
            val working = busy || workspaceLoading

            val businesses: SnapshotStateList<BusinessItem> =
                remember { mutableStateListOf() }

            val emailValid = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()

            fun info(text: String) {
                message = text
                messageIsError = false
            }

            fun clearMessage() {
                message = ""
                messageIsError = false
            }

            fun fail(error: Throwable, fallbackAr: String, fallbackEn: String) {
                message = describeError(error, fallbackAr, fallbackEn)
                messageIsError = true
            }

            suspend fun loadBusinesses() {
                val raw = MarketAiApi.request("/v1/businesses", token = token)
                val loaded = parseBusinesses(raw)
                businesses.clear()
                businesses.addAll(loaded)
                if (loaded.none { it.id == selectedBusiness }) {
                    selectedBusiness = loaded.firstOrNull()?.id.orEmpty()
                }
            }

            fun submitAuth() {
                scope.launch {
                    busy = true
                    clearMessage()
                    try {
                        val isRegister = mode == "register"

                        if (isRegister && fullName.trim().length < 2) {
                            throw IOException(
                                tr("اكتب الاسم الكامل بشكل صحيح.", "Enter your full name.")
                            )
                        }
                        if (isRegister && password.length < 10) {
                            throw IOException(
                                tr(
                                    "كلمة المرور يجب أن تكون 10 أحرف على الأقل.",
                                    "Password must be at least 10 characters."
                                )
                            )
                        }

                        val payload = JSONObject()
                            .put("email", email.trim())
                            .put("password", password)
                        if (isRegister) payload.put("full_name", fullName.trim())

                        val raw = MarketAiApi.request(
                            if (isRegister) "/v1/auth/register" else "/v1/auth/login",
                            method = "POST",
                            payload = payload
                        )

                        val root = JSONObject(raw)
                        val result = root.optJSONObject("data") ?: root
                        val receivedToken = result.firstString("access_token", "token")

                        if (receivedToken.isBlank()) {
                            if (isRegister) {
                                mode = "login"
                                password = ""
                                info(
                                    tr(
                                        "تم إنشاء الحساب. سجّل الدخول الآن.",
                                        "Account created. Please sign in."
                                    )
                                )
                                return@launch
                            }
                            throw IOException(
                                tr(
                                    "الخادم لم يُرجع رمز الدخول.",
                                    "Server did not return an access token."
                                )
                            )
                        }

                        SecureSession.save(context, receivedToken)

                        val user = result.optJSONObject("user") ?: root.optJSONObject("user")
                        userName = user?.firstString("full_name", "name", "email")
                            .orEmpty()
                            .ifBlank { email.trim() }

                        password = ""
                        passwordVisible = false
                        token = receivedToken
                        info(tr("تم تسجيل الدخول بنجاح", "Signed in successfully"))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        fail(error, "تعذر الاتصال بالخادم", "Could not connect to server")
                    } finally {
                        busy = false
                    }
                }
            }

            fun requestPasswordReset() {
                scope.launch {
                    busy = true
                    clearMessage()
                    try {
                        MarketAiApi.request(
                            "/v1/auth/password-reset/request",
                            method = "POST",
                            payload = JSONObject().put("email", email.trim())
                        )
                        info(
                            tr(
                                "إذا كان الحساب موجوداً فستصلك تعليمات الاستعادة.",
                                "If the account exists, reset instructions will be sent."
                            )
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        fail(
                            error,
                            "تعذر إرسال طلب الاستعادة. قد لا تكون خدمة البريد مهيأة على الخادم.",
                            "Reset request failed. Email may not be configured on the server."
                        )
                    } finally {
                        busy = false
                    }
                }
            }

            fun createBusiness() {
                scope.launch {
                    busy = true
                    clearMessage()
                    try {
                        val payload = JSONObject()
                            .put("name", businessName.trim())
                            .put("industry", industry.trim())
                            .put("country", country.trim())
                            .put("preferred_language", language)

                        MarketAiApi.request(
                            "/v1/businesses",
                            method = "POST",
                            token = token,
                            payload = payload
                        )

                        businessName = ""
                        industry = ""
                        country = ""
                        loadBusinesses()

                        info(tr("تمت إضافة النشاط بنجاح", "Business added successfully"))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        fail(error, "فشلت إضافة النشاط", "Could not add business")
                    } finally {
                        busy = false
                    }
                }
            }

            fun generateContent() {
                scope.launch {
                    busy = true
                    output = ""
                    clearMessage()
                    try {
                        val payload = JSONObject()
                            .put("business_id", selectedBusiness)
                            .put("platform", "instagram")
                            .put("objective", objective.trim())
                            .put("tone", "professional")
                            .put("language", language)

                        val raw = MarketAiApi.request(
                            "/v1/ai/content/generate",
                            method = "POST",
                            token = token,
                            payload = payload
                        )

                        output = extractGeneratedText(raw).ifBlank { raw }
                        info(tr("تم استلام نتيجة التوليد", "Generation response received"))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        fail(error, "تعذر توليد المحتوى", "Could not generate content")
                    } finally {
                        busy = false
                    }
                }
            }

            fun copyOutput() {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("MARKET AI", output))
                info(tr("تم نسخ المحتوى", "Content copied"))
            }

            fun shareOutput() {
                try {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, output)
                    }
                    context.startActivity(Intent.createChooser(send, null))
                } catch (error: Exception) {
                    fail(error, "تعذرت مشاركة المحتوى", "Could not share the content")
                }
            }

            fun signOut() {
                SecureSession.clear(context)
                token = ""
                userName = ""
                password = ""
                businesses.clear()
                selectedBusiness = ""
                output = ""
                info(tr("تم تسجيل الخروج", "Signed out"))
            }

            LaunchedEffect(token) {
                if (token.isBlank()) return@LaunchedEffect
                workspaceLoading = true
                try {
                    val raw = MarketAiApi.request("/v1/auth/me", token = token)
                    val root = JSONObject(raw)
                    val user = root.optJSONObject("user")
                        ?: root.optJSONObject("data")
                        ?: root

                    userName = user.firstString("full_name", "name", "email")
                        .ifBlank { email.trim() }

                    loadBusinesses()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: ApiException) {
                    if (error.statusCode == 401) {
                        SecureSession.clear(context)
                        token = ""
                        businesses.clear()
                        selectedBusiness = ""
                        message = tr(
                            "انتهت صلاحية الجلسة. سجّل الدخول من جديد.",
                            "Your session expired. Please sign in again."
                        )
                        messageIsError = true
                    } else {
                        fail(error, "تعذر تحميل البيانات", "Could not load data")
                    }
                } catch (error: Exception) {
                    fail(error, "تعذر الاتصال بالخادم", "Could not connect to server")
                } finally {
                    workspaceLoading = false
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Palette.GradientTop,
                                Palette.GradientMid,
                                Palette.Background
                            )
                        )
                    )
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "MARKET AI",
                        color = Palette.Accent,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    OutlinedButton(
                        onClick = { language = if (isArabic) "en" else "ar" }
                    ) {
                        Text(if (isArabic) "English" else "العربية")
                    }
                }

                Text(
                    tr("مدير التسويق الذكي", "Your AI Marketing Workspace"),
                    color = Color.White,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    tr(
                        "أنشئ حضورك التجاري، وأدر أنشطتك، وولّد محتوى تسويقياً من مكان واحد.",
                        "Manage your business and generate marketing content from one workspace."
                    ),
                    color = Palette.TextMuted,
                    lineHeight = 25.sp
                )

                if (token.isBlank()) {
                    AppCard {
                        Text(
                            if (mode == "login") {
                                tr("مرحباً بعودتك", "Welcome back")
                            } else {
                                tr("أنشئ حسابك", "Create your account")
                            },
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (mode == "register") {
                            AppField(
                                fullName,
                                { fullName = it },
                                tr("الاسم الكامل", "Full name"),
                                enabled = !working
                            )
                        }

                        AppField(
                            email,
                            { email = it },
                            tr("البريد الإلكتروني", "Email"),
                            keyboardType = KeyboardType.Email,
                            enabled = !working
                        )
                        AppField(
                            password,
                            { password = it },
                            tr("كلمة المرور", "Password"),
                            password = true,
                            passwordVisible = passwordVisible,
                            onTogglePassword = { passwordVisible = !passwordVisible },
                            toggleLabel = if (passwordVisible) {
                                tr("إخفاء", "Hide")
                            } else {
                                tr("إظهار", "Show")
                            },
                            imeAction = ImeAction.Done,
                            enabled = !working
                        )

                        if (mode == "register") {
                            Text(
                                tr(
                                    "كلمة المرور: 10 أحرف على الأقل.",
                                    "Password: at least 10 characters."
                                ),
                                color = Palette.TextMuted,
                                fontSize = 12.sp
                            )
                        }

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !working &&
                                emailValid &&
                                password.isNotBlank() &&
                                (
                                    mode == "login" ||
                                        (fullName.trim().length >= 2 && password.length >= 10)
                                    ),
                            onClick = { submitAuth() }
                        ) {
                            Text(
                                if (busy) {
                                    tr("جارٍ الاتصال...", "Connecting...")
                                } else {
                                    tr("متابعة", "Continue")
                                }
                            )
                        }

                        if (mode == "login") {
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !working && emailValid,
                                onClick = { requestPasswordReset() }
                            ) {
                                Text(tr("نسيت كلمة المرور؟", "Forgot password?"))
                            }
                        }

                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !working,
                            onClick = {
                                mode = if (mode == "login") "register" else "login"
                                clearMessage()
                            }
                        ) {
                            Text(
                                if (mode == "login") {
                                    tr("إنشاء حساب جديد", "Create an account")
                                } else {
                                    tr("لدي حساب بالفعل", "I already have an account")
                                }
                            )
                        }
                    }
                } else {
                    AppCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    tr("مساحة العمل", "Workspace"),
                                    color = Palette.Accent
                                )
                                Text(
                                    userName.ifBlank { email },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(onClick = { signOut() }) {
                                Text(tr("خروج", "Sign out"))
                            }
                        }

                        Text(
                            tr("أنشطتك التجارية", "Your businesses"),
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (working) {
                            CircularProgressIndicator(color = Palette.Accent)
                        }

                        if (businesses.isEmpty() && !workspaceLoading) {
                            Text(
                                tr(
                                    "لا توجد أنشطة معروضة حالياً. أضف نشاطك التجاري من الأسفل.",
                                    "No businesses yet. Add one below."
                                ),
                                color = Palette.TextMuted
                            )
                        }

                        businesses.forEach { item ->
                            val selected = selectedBusiness == item.id
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (selected) {
                                        Palette.AccentSoft
                                    } else {
                                        Color.Transparent
                                    }
                                ),
                                onClick = {
                                    selectedBusiness = item.id
                                    clearMessage()
                                }
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        (if (selected) "✓  " else "") + item.name,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        listOf(item.industry, item.country)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        color = Palette.TextMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        Text(
                            tr("إضافة نشاط تجاري", "Add a business"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )

                        AppField(
                            businessName,
                            { businessName = it },
                            tr("اسم النشاط التجاري", "Business name"),
                            enabled = !working
                        )
                        AppField(
                            industry,
                            { industry = it },
                            tr("المجال أو التخصص", "Industry"),
                            enabled = !working
                        )
                        AppField(
                            country,
                            { country = it },
                            tr("الدولة", "Country"),
                            imeAction = ImeAction.Done,
                            enabled = !working
                        )

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !working &&
                                businessName.isNotBlank() &&
                                industry.isNotBlank() &&
                                country.isNotBlank(),
                            onClick = { createBusiness() }
                        ) {
                            Text(tr("إضافة النشاط", "Create business"))
                        }
                    }

                    AppCard {
                        Text(
                            tr("استوديو المحتوى بالذكاء الاصطناعي", "AI Content Studio"),
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            if (businesses.isEmpty()) {
                                tr(
                                    "أضف نشاطاً تجارياً أولاً ثم اكتب هدف المنشور.",
                                    "Add a business first, then describe your post objective."
                                )
                            } else {
                                tr(
                                    "اختر نشاطاً تجارياً واكتب هدف المنشور.",
                                    "Choose a business and describe your post objective."
                                )
                            },
                            color = Palette.TextMuted
                        )

                        AppField(
                            objective,
                            { objective = it.take(500) },
                            tr("ما الهدف من المنشور؟", "What is the post objective?"),
                            singleLine = false,
                            imeAction = ImeAction.Default,
                            supportingText = "${objective.trim().length}/500",
                            enabled = !working
                        )

                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !working &&
                                selectedBusiness.isNotBlank() &&
                                objective.trim().length in 3..500,
                            onClick = { generateContent() }
                        ) {
                            Text(
                                if (busy) {
                                    tr("جارٍ إنشاء المحتوى...", "Generating...")
                                } else {
                                    tr("إنشاء محتوى Instagram", "Generate Instagram content")
                                }
                            )
                        }

                        if (output.isNotBlank()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = Palette.SurfaceElevated
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        output,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(15.dp),
                                        color = Color.White,
                                        lineHeight = 25.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = { copyOutput() }
                                ) {
                                    Text(tr("نسخ المحتوى", "Copy content"))
                                }
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = { shareOutput() }
                                ) {
                                    Text(tr("مشاركة", "Share"))
                                }
                            }
                        }
                    }
                }

                if (message.isNotBlank()) {
                    Text(
                        message,
                        color = if (messageIsError) Palette.Error else Palette.Success,
                        lineHeight = 22.sp
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "MARKET AI · v${BuildConfig.VERSION_NAME}",
                    color = Palette.TextFaint,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun AppCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Palette.SurfaceCard),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
            content = content
        )
    }
}

@Composable
private fun AppField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: (() -> Unit)? = null,
    toggleLabel: String = "",
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    supportingText: String? = null,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        maxLines = if (singleLine) 1 else 6,
        visualTransformation = if (password && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (password && onTogglePassword != null) {
            {
                TextButton(onClick = onTogglePassword) {
                    Text(toggleLabel)
                }
            }
        } else {
            null
        },
        supportingText = if (supportingText != null) {
            { Text(supportingText) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboardType,
            imeAction = imeAction
        )
    )
}
