package com.marketai.app

import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProperties.BLOCK_MODE_GCM
import android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            MarketAiApp()
        }
    }
}

/* -------------------- Secure session -------------------- */

private object SecureSession {
    private const val PREFS = "market_ai_secure_session"
    private const val TOKEN = "encrypted_token"
    private const val IV = "token_iv"
    private const val KEY_ALIAS = "market_ai_session_key"

    private fun getKey(): SecretKey {
        val keyStore = java.security.KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)

        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(BLOCK_MODE_GCM)
            .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()

        generator.init(spec)
        return generator.generateKey()
    }

    /** Returns false if the session could not be stored; the app keeps working in memory. */
    fun save(context: android.content.Context, token: String): Boolean {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getKey())

            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))

            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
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

    fun read(context: android.content.Context): String? {
        return try {
            val prefs = context.getSharedPreferences(
                PREFS,
                android.content.Context.MODE_PRIVATE
            )

            val encryptedText = prefs.getString(TOKEN, null) ?: return null
            val ivText = prefs.getString(IV, null) ?: return null

            val encrypted = Base64.decode(encryptedText, Base64.NO_WRAP)
            val iv = Base64.decode(ivText, Base64.NO_WRAP)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getKey(),
                GCMParameterSpec(128, iv)
            )

            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (error: Exception) {
            clear(context)
            null
        }
    }

    fun clear(context: android.content.Context) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .remove(TOKEN)
            .remove(IV)
            .apply()
    }
}

/* -------------------- API client -------------------- */

private class ApiException(
    val statusCode: Int,
    val serverMessage: String?
) : IOException(serverMessage ?: "HTTP $statusCode")

private class ConfigurationException : IOException("API base URL is not configured")

/** Suspends until the call completes and cancels the HTTP call if the coroutine is cancelled. */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { this@await.cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }

        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
    })
}

/** Extracts a readable message from FastAPI-style or generic error bodies. */
private fun parseServerError(body: String): String? {
    return try {
        val json = JSONObject(body)
        val fromDetail: String? = when (val detail = json.opt("detail")) {
            is String -> detail.takeIf { it.isNotBlank() }
            is JSONArray -> detail.optJSONObject(0)?.optString("msg")?.takeIf { it.isNotBlank() }
            else -> null
        }
        fromDetail ?: json.optString("message").takeIf { it.isNotBlank() }
    } catch (error: Exception) {
        null
    }
}

private fun errorMessage(error: Throwable, arabic: Boolean): String = when (error) {
    is ApiException -> error.serverMessage
        ?: if (arabic) "تعذر تنفيذ الطلب (HTTP ${error.statusCode})"
        else "Request failed (HTTP ${error.statusCode})"

    is ConfigurationException ->
        if (arabic) "رابط الخادم غير مضبوط في إعدادات التطبيق"
        else "The server address is not configured in the app"

    is SocketTimeoutException ->
        if (arabic) "السيرفر يستغرق وقتاً للتشغيل، حاول مرة ثانية بعد لحظات."
        else "The server is taking a while to start. Please try again in a moment."

    is UnknownHostException ->
        if (arabic) "لا يوجد اتصال بالإنترنت."
        else "No internet connection."

    is ConnectException ->
        if (arabic) "تعذر الوصول إلى الخادم. تحقق من الاتصال وحاول مجدداً."
        else "Could not reach the server. Check your connection and try again."

    is JSONException ->
        if (arabic) "استجابة غير متوقعة من الخادم."
        else "Unexpected response from the server."

    is IOException -> error.message?.takeIf { it.isNotBlank() }
        ?: if (arabic) "تعذر الاتصال بالخادم" else "Could not connect to the server"

    else -> error.message?.takeIf { it.isNotBlank() }
        ?: if (arabic) "حدث خطأ غير متوقع" else "An unexpected error occurred"
}

private object MarketAiApi {
    private const val MAX_RETRIES = 2
    private const val RETRY_DELAY_MS = 3_000L

    // Render's free tier sleeps when idle and needs up to ~60s to wake up,
    // so the timeouts are intentionally generous.
    private val client = OkHttpClient.Builder()
        .connectTimeout(75, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(): String {
        val base = BuildConfig.API_BASE_URL.trim().trimEnd('/')
        if (base.isBlank() || base.contains("YOUR-BACKEND-URL")) {
            throw ConfigurationException()
        }
        return base
    }

    /** Wakes the sleeping server in the background. Any HTTP reply means it is awake. */
    suspend fun wakeUp() {
        val base = try {
            baseUrl()
        } catch (error: ConfigurationException) {
            return
        }

        withContext(Dispatchers.IO) {
            for (attempt in 1..3) {
                try {
                    val request = Request.Builder().url(base).get().build()
                    client.newCall(request).await().close()
                    return@withContext
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                    delay(2_000L * attempt)
                }
            }
        }
    }

    /**
     * Sends a request. Retries are limited to safe cases so that creating data
     * is never duplicated: GET (and calls flagged [retryOnTimeout]) retry on any
     * network failure; everything else retries only if the connection failed
     * before reaching the server, or the gateway answered 502/503/504.
     */
    suspend fun request(
        path: String,
        method: String = "GET",
        token: String? = null,
        payload: JSONObject? = null,
        retryOnTimeout: Boolean = method.equals("GET", ignoreCase = true)
    ): String = withContext(Dispatchers.IO) {
        val base = baseUrl()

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

        var lastError: IOException? = null

        for (attempt in 0..MAX_RETRIES) {
            val isLastAttempt = attempt == MAX_RETRIES

            try {
                val (code, body) = client.newCall(builder.build()).await().use { response ->
                    response.code to response.body?.string().orEmpty()
                }

                if (code in 200..299) return@withContext body

                if (code in 502..504 && !isLastAttempt) {
                    lastError = IOException("HTTP $code")
                } else {
                    throw ApiException(code, parseServerError(body))
                }
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                val retryable = retryOnTimeout || e is ConnectException
                if (!retryable || isLastAttempt) throw e
            }

            delay(RETRY_DELAY_MS * (attempt + 1))
        }

        throw lastError ?: IOException("Unknown network error")
    }
}

/* -------------------- Models and JSON helpers -------------------- */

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

private fun JSONObject.unwrapObject(): JSONObject {
    val data = opt("data")
    return if (data is JSONObject) data else this
}

private fun parseBusinesses(raw: String): List<BusinessItem> {
    val root = raw.trim()
    val array = when {
        root.startsWith("[") -> JSONArray(root)
        root.startsWith("{") -> {
            val json = JSONObject(root)
            json.optJSONArray("items")
                ?: json.optJSONArray("results")
                ?: json.optJSONArray("businesses")
                ?: json.optJSONArray("data")
                ?: json.optJSONObject("data")?.optJSONArray("items")
                ?: JSONArray()
        }
        else -> JSONArray()
    }

    val result = mutableListOf<BusinessItem>()

    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue

        val id = when (val value = item.opt("id")) {
            is String -> value
            is Number -> value.toString()
            else -> item.optString("business_id", "")
        }

        val name = item.firstString("name", "business_name", "title")
        if (id.isBlank() || name.isBlank()) continue

        result.add(
            BusinessItem(
                id = id,
                name = name,
                industry = item.firstString("industry", "category"),
                country = item.firstString("country", "location")
            )
        )
    }

    return result
}


/**
 * Parses a collection response without silently treating an unknown response shape as empty.
 */
private fun parseExportArray(raw: String, vararg keys: String): JSONArray {
    val trimmed = raw.trim()
    if (trimmed.startsWith("[")) return JSONArray(trimmed)
    if (!trimmed.startsWith("{")) {
        throw JSONException("استجابة القائمة ليست JSON صالحاً")
    }

    val root = JSONObject(trimmed)
    for (key in keys) {
        root.optJSONArray(key)?.let { return it }
    }

    val data = root.opt("data")
    if (data is JSONArray) return data
    if (data is JSONObject) {
        for (key in keys) {
            data.optJSONArray(key)?.let { return it }
        }
        for (key in arrayOf("items", "results", "businesses", "history", "content")) {
            data.optJSONArray(key)?.let { return it }
        }
    }

    for (key in arrayOf("items", "results", "businesses", "history", "content")) {
        root.optJSONArray(key)?.let { return it }
    }

    throw JSONException("لم يتم العثور على قائمة البيانات المتوقعة في استجابة الخادم")
}

/** Copies only explicitly approved fields into a new JSON object. */
private fun copyAllowedFields(source: JSONObject, vararg fields: String): JSONObject {
    val result = JSONObject()
    fields.forEach { field ->
        if (source.has(field) && !source.isNull(field)) {
            result.put(field, source.get(field))
        }
    }
    return result
}

private fun exportAccountObject(raw: String): JSONObject {
    val root = JSONObject(raw)
    val account = root.optJSONObject("user")
        ?: root.optJSONObject("data")?.optJSONObject("user")
        ?: root.optJSONObject("data")
        ?: root

    val id = account.opt("id")
    val email = account.optString("email", "").trim()
    if (id == null || id == JSONObject.NULL || id.toString().isBlank() || email.isBlank()) {
        throw JSONException("بيانات الحساب غير مكتملة: لم يتم العثور على id و email")
    }

    return copyAllowedFields(account, "id", "email", "full_name", "is_active")
}

private fun buildPartialExportJson(
    accountRaw: String,
    businessesRaw: String,
    historyRaw: String
): String {
    val account = exportAccountObject(accountRaw)

    val businessesSource = parseExportArray(
        businessesRaw, "items", "results", "businesses"
    )
    val businesses = JSONArray()
    for (index in 0 until businessesSource.length()) {
        val item = businessesSource.optJSONObject(index)
            ?: throw JSONException("بيانات أحد الأنشطة التجارية غير صالحة")
        businesses.put(
            copyAllowedFields(
                item, "id", "name", "industry", "country", "preferred_language"
            )
        )
    }

    val historySource = parseExportArray(
        historyRaw, "items", "results", "history", "content"
    )
    val history = JSONArray()
    for (index in 0 until minOf(historySource.length(), 100)) {
        val item = historySource.optJSONObject(index)
            ?: throw JSONException("أحد سجلات المحتوى غير صالح")
        history.put(
            copyAllowedFields(
                item,
                "id",
                "business_id",
                "platform",
                "objective",
                "language",
                "content",
                "created_at"
            )
        )
    }

    return JSONObject()
        .put("export_type", "partial")
        .put("is_full_database_backup", false)
        .put("content_history_limit", 100)
        .put(
            "warning_ar",
            "هذا الملف يحتوي على بيانات الحساب والأنشطة التجارية وآخر 100 سجل محتوى فقط، وليس نسخة احتياطية كاملة من قاعدة البيانات."
        )
        .put("account", account)
        .put("businesses", businesses)
        .put("content_history", history)
        .toString(2)
}

private fun extractGeneratedText(raw: String): String {
    return try {
        val root = JSONObject(raw)
        val json = root.unwrapObject()

        json.firstString(
            "content",
            "generated_content",
            "text",
            "output",
            "result",
            "message"
        ).ifBlank {
            root.firstString(
                "content",
                "generated_content",
                "text",
                "output",
                "result",
                "message"
            )
        }
    } catch (error: Exception) {
        raw.takeIf { it.isNotBlank() && !it.trim().startsWith("{") }
            ?: ""
    }
}

/* -------------------- Main application -------------------- */

@Composable
fun MarketAiApp() {
    val context = LocalContext.current
    val background = Color(0xFF080D19)

    var language by rememberSaveable { mutableStateOf("ar") }
    val isArabic = language == "ar"

    CompositionLocalProvider(
        LocalLayoutDirection provides
            if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Color(0xFF51D6D0),
                secondary = Color(0xFF8B9CFF),
                background = background,
                surface = Color(0xFF111A2B)
            )
        ) {
            var mode by rememberSaveable { mutableStateOf("login") }
            var token by remember {
                mutableStateOf(SecureSession.read(context).orEmpty())
            }

            var userName by remember { mutableStateOf("") }
            var email by rememberSaveable { mutableStateOf("") }
            // The password is deliberately not saved in instance state.
            var password by remember { mutableStateOf("") }
            var fullName by rememberSaveable { mutableStateOf("") }

            var businessName by rememberSaveable { mutableStateOf("") }
            var industry by rememberSaveable { mutableStateOf("") }
            var country by rememberSaveable { mutableStateOf("") }

            var objective by rememberSaveable { mutableStateOf("") }
            var selectedBusiness by rememberSaveable { mutableStateOf("") }

            var output by rememberSaveable { mutableStateOf("") }
            var message by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            var slow by remember { mutableStateOf(false) }

            val businesses = remember {
                mutableStateListOf<BusinessItem>()
            }

            val scope = rememberCoroutineScope()
            var pendingExportJson by remember { mutableStateOf<String?>(null) }

            fun tr(ar: String, en: String): String =
                if (isArabic) ar else en

            val exportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri == null) {
                    pendingExportJson = null
                    message = tr("تم إلغاء اختيار مكان حفظ الملف.", "File save was cancelled.")
                } else {
                    val jsonToSave = pendingExportJson
                    pendingExportJson = null
                    if (jsonToSave == null) {
                        message = tr("لا توجد بيانات جاهزة للحفظ.", "There is no export data ready to save.")
                    } else {
                        scope.launch {
                            busy = true
                            message = ""
                            try {
                                withContext(Dispatchers.IO) {
                                    val stream = context.contentResolver.openOutputStream(uri)
                                        ?: throw IOException("تعذر فتح الملف للكتابة")
                                    stream.use {
                                        it.write(jsonToSave.toByteArray(Charsets.UTF_8))
                                        it.flush()
                                    }
                                }
                                message = tr(
                                    "تم تصدير بياناتك وحفظ الملف بنجاح على جهازك.",
                                    "Your data was exported and saved successfully on your device."
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                message = tr(
                                    "فشل حفظ ملف التصدير: ${error.message ?: "خطأ غير معروف"}",
                                    "Could not save the export file: ${error.message ?: "Unknown error"}"
                                )
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }

            // Wake the (possibly sleeping) server as soon as the app opens.
            LaunchedEffect(Unit) {
                try {
                    MarketAiApi.wakeUp()
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                }
            }

            // Show a friendly hint if a request takes unusually long.
            LaunchedEffect(busy) {
                slow = false
                if (busy) {
                    delay(8_000)
                    slow = true
                }
            }

            suspend fun loadBusinesses() {
                val raw = MarketAiApi.request(
                    path = "/v1/businesses",
                    token = token
                )

                val loaded = parseBusinesses(raw)
                businesses.clear()
                businesses.addAll(loaded)

                if (loaded.none { it.id == selectedBusiness }) {
                    selectedBusiness = loaded.firstOrNull()?.id.orEmpty()
                }
            }

            LaunchedEffect(token) {
                if (token.isNotBlank()) {
                    try {
                        val meRaw = MarketAiApi.request(
                            path = "/v1/auth/me",
                            token = token
                        )

                        val meRoot = JSONObject(meRaw)
                        val me = meRoot.optJSONObject("user")
                            ?: meRoot.optJSONObject("data")
                            ?: meRoot

                        userName = me.firstString(
                            "full_name",
                            "name",
                            "email"
                        ).ifBlank { email }

                        loadBusinesses()
                        message = ""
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
                        } else {
                            message = errorMessage(error, isArabic)
                        }
                    } catch (error: Exception) {
                        message = errorMessage(error, isArabic)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF20234C),
                                Color(0xFF10172A),
                                background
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
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "MARKET AI",
                        color = Color(0xFF51D6D0),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    OutlinedButton(
                        onClick = {
                            language = if (isArabic) "en" else "ar"
                        }
                    ) {
                        Text(if (isArabic) "English" else "العربية")
                    }
                }

                Text(
                    tr(
                        "مدير التسويق الذكي",
                        "Your AI Marketing Workspace"
                    ),
                    color = Color.White,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    tr(
                        "أنشئ حضورك التجاري، وأدر أنشطتك، وولّد محتوى تسويقياً من مكان واحد.",
                        "Manage your business and generate marketing content from one workspace."
                    ),
                    color = Color(0xFFB7C1D4),
                    lineHeight = 25.sp
                )

                if (token.isBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xEE111A2B)
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            Text(
                                tr(
                                    if (mode == "login") "مرحباً بعودتك" else "أنشئ حسابك",
                                    if (mode == "login") "Welcome back" else "Create your account"
                                ),
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                tr(
                                    if (mode == "login") "سجّل الدخول للمتابعة إلى مساحة عملك." else "أدخل بياناتك لإنشاء حساب جديد.",
                                    if (mode == "login") "Sign in to continue to your workspace." else "Enter your details to create an account."
                                ),
                                color = Color(0xFFB7C1D4)
                            )

                            if (mode == "register") {
                                AppField(
                                    value = fullName,
                                    onValueChange = { fullName = it },
                                    label = tr("الاسم الكامل", "Full name")
                                )
                            }

                            AppField(
                                value = email,
                                onValueChange = { email = it },
                                label = tr("البريد الإلكتروني", "Email"),
                                keyboardType = KeyboardType.Email
                            )

                            AppField(
                                value = password,
                                onValueChange = { password = it },
                                label = tr("كلمة المرور", "Password"),
                                password = true
                            )

                            if (busy) {
                                BusyNotice(
                                    slow = slow,
                                    slowText = tr(
                                        "السيرفر يستيقظ... قد يستغرق الأمر حتى دقيقة.",
                                        "The server is waking up... this can take up to a minute."
                                    )
                                )
                            }

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy &&
                                    email.isNotBlank() &&
                                    password.isNotBlank() &&
                                    (mode == "login" || fullName.isNotBlank()),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        message = ""

                                        try {
                                            val payload = JSONObject()
                                                .put("email", email.trim())
                                                .put("password", password)

                                            if (mode == "register") {
                                                payload.put(
                                                    "full_name",
                                                    fullName.trim()
                                                )
                                            }

                                            val endpoint = if (mode == "login") {
                                                "/v1/auth/login"
                                            } else {
                                                "/v1/auth/register"
                                            }

                                            val raw = MarketAiApi.request(
                                                path = endpoint,
                                                method = "POST",
                                                payload = payload,
                                                // Login is safe to retry; registration is not.
                                                retryOnTimeout = mode == "login"
                                            )

                                            val root = JSONObject(raw)
                                            val result = root.optJSONObject("data")
                                                ?: root

                                            val receivedToken = result.firstString(
                                                "access_token",
                                                "token"
                                            )

                                            if (receivedToken.isBlank()) {
                                                throw IOException(
                                                    tr(
                                                        "الخادم لم يُرجع رمز الدخول المتوقع.",
                                                        "The server did not return an access token."
                                                    )
                                                )
                                            }

                                            SecureSession.save(context, receivedToken)
                                            token = receivedToken

                                            val user = result.optJSONObject("user")
                                                ?: root.optJSONObject("user")

                                            userName = user?.firstString(
                                                "full_name",
                                                "name",
                                                "email"
                                            ).orEmpty().ifBlank {
                                                email.trim()
                                            }

                                            password = ""
                                            message = tr(
                                                "تم تسجيل الدخول بنجاح",
                                                "Signed in successfully"
                                            )
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            message = errorMessage(error, isArabic)
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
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
                                    enabled = !busy && email.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            message = ""

                                            try {
                                                val payload = JSONObject()
                                                    .put("email", email.trim())

                                                val raw = MarketAiApi.request(
                                                    path = "/v1/auth/password-reset/request",
                                                    method = "POST",
                                                    payload = payload,
                                                    retryOnTimeout = true
                                                )

                                                val result = runCatching {
                                                    JSONObject(raw)
                                                }.getOrNull()

                                                message = result?.firstString(
                                                    "message",
                                                    "detail"
                                                )?.takeIf { it.isNotBlank() }
                                                    ?: tr(
                                                        "إذا كان الحساب موجوداً فستصلك تعليمات الاستعادة.",
                                                        "If the account exists, reset instructions will be sent."
                                                    )
                                            } catch (error: CancellationException) {
                                                throw error
                                            } catch (error: Exception) {
                                                message = errorMessage(error, isArabic)
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        tr(
                                            "نسيت كلمة المرور؟",
                                            "Forgot password?"
                                        )
                                    )
                                }
                            }

                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                onClick = {
                                    mode = if (mode == "login") "register" else "login"
                                    message = ""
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
                    }
                } else {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xEE111A2B)
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        tr("مساحة العمل", "Workspace"),
                                        color = Color(0xFF51D6D0)
                                    )
                                    Text(
                                        userName.ifBlank { email },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        SecureSession.clear(context)
                                        token = ""
                                        userName = ""
                                        businesses.clear()
                                        selectedBusiness = ""
                                        output = ""
                                        message = tr(
                                            "تم تسجيل الخروج",
                                            "Signed out"
                                        )
                                    }
                                ) {
                                    Text(tr("خروج", "Sign out"))
                                }
                            }

                            Text(
                                tr(
                                    "يمكنك تنزيل ملف JSON جزئي يحتوي على بيانات حسابك وأنشطتك وآخر 100 سجل محتوى فقط. هذا ليس نسخة احتياطية كاملة.",
                                    "Download a partial JSON file containing your account, businesses, and latest 100 content records only. This is not a full backup."
                                ),
                                color = Color(0xFFB7C1D4),
                                lineHeight = 21.sp,
                                fontSize = 13.sp
                            )

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        message = ""
                                        try {
                                            // Do not open the save dialog until all three GET requests succeed.
                                            val accountRaw = MarketAiApi.request(
                                                path = "/v1/auth/me",
                                                token = token
                                            )
                                            val businessesRaw = MarketAiApi.request(
                                                path = "/v1/businesses",
                                                token = token
                                            )
                                            val historyRaw = MarketAiApi.request(
                                                path = "/v1/ai/content/history?limit=100",
                                                token = token
                                            )

                                            val exportJson = withContext(Dispatchers.Default) {
                                                buildPartialExportJson(
                                                    accountRaw = accountRaw,
                                                    businessesRaw = businessesRaw,
                                                    historyRaw = historyRaw
                                                )
                                            }

                                            pendingExportJson = exportJson
                                            busy = false
                                            exportLauncher.launch("market-ai-export.json")
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            message = tr(
                                                "تعذر تجهيز ملف التصدير، ولم يتم حفظ ملف ناقص: ${errorMessage(error, true)}",
                                                "Could not prepare the export; no incomplete file was saved: ${errorMessage(error, false)}"
                                            )
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                            ) {
                                Text(
                                    if (busy) {
                                        tr("جارٍ تجهيز البيانات...", "Preparing data...")
                                    } else {
                                        tr("تصدير بياناتي", "Export my data")
                                    }
                                )
                            }

                            Text(
                                tr("أنشطتك التجارية", "Your businesses"),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (busy) {
                                BusyNotice(
                                    slow = slow,
                                    slowText = tr(
                                        "السيرفر يستيقظ... قد يستغرق الأمر حتى دقيقة.",
                                        "The server is waking up... this can take up to a minute."
                                    )
                                )
                            }

                            if (businesses.isEmpty()) {
                                Text(
                                    tr(
                                        "لا توجد أنشطة معروضة حالياً. أضف نشاطك التجاري من الأسفل.",
                                        "No businesses are shown yet. Add one below."
                                    ),
                                    color = Color(0xFFB7C1D4)
                                )
                            }

                            businesses.forEach { item ->
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        selectedBusiness = item.id
                                        message = ""
                                    }
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            (if (selectedBusiness == item.id) "✓  " else "") +
                                                item.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            listOf(item.industry, item.country)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            color = Color(0xFFB7C1D4),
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
                                value = businessName,
                                onValueChange = { businessName = it },
                                label = tr("اسم النشاط التجاري", "Business name")
                            )

                            AppField(
                                value = industry,
                                onValueChange = { industry = it },
                                label = tr("المجال أو التخصص", "Industry")
                            )

                            AppField(
                                value = country,
                                onValueChange = { country = it },
                                label = tr("الدولة", "Country")
                            )

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy &&
                                    businessName.isNotBlank() &&
                                    industry.isNotBlank() &&
                                    country.isNotBlank(),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        message = ""

                                        try {
                                            val payload = JSONObject()
                                                .put("name", businessName.trim())
                                                .put("industry", industry.trim())
                                                .put("country", country.trim())
                                                .put("preferred_language", language)

                                            MarketAiApi.request(
                                                path = "/v1/businesses",
                                                method = "POST",
                                                token = token,
                                                payload = payload
                                            )

                                            businessName = ""
                                            industry = ""
                                            country = ""

                                            loadBusinesses()

                                            message = tr(
                                                "تمت إضافة النشاط بنجاح",
                                                "Business added successfully"
                                            )
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            message = errorMessage(error, isArabic)
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                            ) {
                                Text(tr("إضافة النشاط", "Create business"))
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xEE111A2B)
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            Text(
                                tr(
                                    "استوديو المحتوى بالذكاء الاصطناعي",
                                    "AI Content Studio"
                                ),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                tr(
                                    "اختر نشاطاً تجارياً واكتب هدف المنشور.",
                                    "Choose a business and describe your post objective."
                                ),
                                color = Color(0xFFB7C1D4)
                            )

                            AppField(
                                value = objective,
                                onValueChange = { objective = it.take(500) },
                                label = tr(
                                    "ما الهدف من المنشور؟",
                                    "What is the post objective?"
                                ),
                                singleLine = false
                            )

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy &&
                                    selectedBusiness.isNotBlank() &&
                                    objective.trim().length >= 3,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        output = ""
                                        message = ""

                                        try {
                                            val payload = JSONObject()
                                                .put("business_id", selectedBusiness)
                                                .put("platform", "instagram")
                                                .put("objective", objective.trim())
                                                .put("tone", "professional")
                                                .put("language", language)

                                            val raw = MarketAiApi.request(
                                                path = "/v1/ai/content/generate",
                                                method = "POST",
                                                token = token,
                                                payload = payload
                                            )

                                            output = extractGeneratedText(raw)

                                            if (output.isBlank()) {
                                                output = raw
                                            }

                                            message = tr(
                                                "تم استلام نتيجة التوليد",
                                                "Generation response received"
                                            )
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            message = errorMessage(error, isArabic)
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                            ) {
                                Text(
                                    if (busy) {
                                        tr("جارٍ إنشاء المحتوى...", "Generating...")
                                    } else {
                                        tr(
                                            "إنشاء محتوى Instagram",
                                            "Generate Instagram content"
                                        )
                                    }
                                )
                            }

                            if (output.isNotBlank()) {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = Color(0xFF1B2940)
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(
                                        output,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(15.dp),
                                        color = Color.White,
                                        lineHeight = 25.sp
                                    )
                                }

                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        val clipboard = context.getSystemService(
                                            android.content.Context.CLIPBOARD_SERVICE
                                        ) as android.content.ClipboardManager

                                        clipboard.setPrimaryClip(
                                            android.content.ClipData.newPlainText(
                                                "MARKET AI",
                                                output
                                            )
                                        )

                                        message = tr(
                                            "تم نسخ المحتوى",
                                            "Content copied"
                                        )
                                    }
                                ) {
                                    Text(tr("نسخ المحتوى", "Copy content"))
                                }
                            }
                        }
                    }
                }

                if (message.isNotBlank()) {
                    Text(
                        message,
                        color = Color(0xFF8FE8DE),
                        lineHeight = 22.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "MARKET AI",
                    color = Color(0xFF7F8CA5),
                    fontSize = 11.sp
                )
            }
        }
    }
}

/* -------------------- Reusable UI -------------------- */

@Composable
private fun BusyNotice(slow: Boolean, slowText: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(color = Color(0xFF51D6D0))
        if (slow) {
            Text(
                slowText,
                color = Color(0xFFB7C1D4),
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun AppField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        visualTransformation = if (password) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboardType
        )
    )
}
