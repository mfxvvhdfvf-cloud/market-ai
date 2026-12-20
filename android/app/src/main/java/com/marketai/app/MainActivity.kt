package com.marketai.app

import android.os.Bundle
import android.content.Context
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MarketAiApp() }
    }
}

private object SecureSession {
    private const val PREFS = "market_ai_secure_session"
    private const val TOKEN = "encrypted_token"
    private const val IV = "token_iv"
    private const val KEY_ALIAS = "market_ai_session_key"

    private fun getKey(): SecretKey {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore")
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
            .setRandomizedEncryptionRequired(true)
            .build()

        generator.init(spec)
        return generator.generateKey()
    }

    fun save(context: Context, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getKey())
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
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
        } catch (_: Exception) {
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
    ): String = withContext(Dispatchers.IO) {
        val base = BuildConfig.API_BASE_URL.trim().trimEnd('/')
        if (base.isBlank()) throw IOException("رابط الخادم غير مضبوط")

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
                    json.optString("detail")
                        .ifBlank { json.optString("message") }
                        .ifBlank { "حدث خطأ (HTTP ${response.code})" }
                } catch (_: Exception) {
                    "حدث خطأ (HTTP ${response.code})"
                }

                val friendly = when (response.code) {
                    401 -> "بيانات الدخول غير صحيحة أو انتهت الجلسة."
                    403 -> "ليس لديك صلاحية لتنفيذ هذا الطلب."
                    409 -> "هذا الحساب أو العنصر موجود مسبقاً."
                    422 -> "تحقق من البيانات المدخلة وحاول مجدداً."
                    503 -> "الخدمة غير متاحة حالياً. قد تحتاج إعدادات الخادم."
                    else -> detail
                }

                throw ApiException(response.code, friendly)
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
    val array = try {
        when {
            raw.trim().startsWith("[") -> JSONArray(raw)
            raw.trim().startsWith("{") -> {
                val json = JSONObject(raw)
                json.optJSONArray("items")
                    ?: json.optJSONArray("results")
                    ?: json.optJSONArray("businesses")
                    ?: json.optJSONArray("data")
                    ?: json.optJSONObject("data")?.optJSONArray("items")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }
    } catch (_: Exception) {
        JSONArray()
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
    } catch (_: Exception) {
        raw.takeIf { it.isNotBlank() } ?: ""
    }
}

@Composable
fun MarketAiApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var language by remember { mutableStateOf("ar") }
    val isArabic = language == "ar"
    fun tr(ar: String, en: String) = if (isArabic) ar else en

    CompositionLocalProvider(
        LocalLayoutDirection provides
            if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Color(0xFF51D6D0),
                secondary = Color(0xFF8B9CFF),
                background = Color(0xFF080D19),
                surface = Color(0xFF111A2B)
            )
        ) {
            var mode by remember { mutableStateOf("login") }
            var token by remember {
                mutableStateOf(SecureSession.read(context).orEmpty())
            }
            var userName by remember { mutableStateOf("") }
            var email by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var fullName by remember { mutableStateOf("") }

            var businessName by remember { mutableStateOf("") }
            var industry by remember { mutableStateOf("") }
            var country by remember { mutableStateOf("") }
            var objective by remember { mutableStateOf("") }
            var selectedBusiness by remember { mutableStateOf("") }

            var output by remember { mutableStateOf("") }
            var message by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }

            val businesses: SnapshotStateList<BusinessItem> =
                remember { mutableStateListOf() }

            suspend fun loadBusinesses() {
                val raw = MarketAiApi.request(
                    "/v1/businesses",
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
                        val raw = MarketAiApi.request(
                            "/v1/auth/me",
                            token = token
                        )
                        val root = JSONObject(raw)
                        val user = root.optJSONObject("user")
                            ?: root.optJSONObject("data")
                            ?: root

                        userName = user.firstString(
                            "full_name",
                            "name",
                            "email"
                        ).ifBlank { email }

                        loadBusinesses()
                        message = ""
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
                            message = error.message ?: tr(
                                "تعذر تحميل البيانات",
                                "Could not load data"
                            )
                        }
                    } catch (error: Exception) {
                        message = error.message ?: tr(
                            "تعذر الاتصال بالخادم",
                            "Could not connect to server"
                        )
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
                                Color(0xFF080D19)
                            )
                        )
                    )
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
                                    tr("الاسم الكامل", "Full name")
                                )
                            }

                            AppField(
                                email,
                                { email = it },
                                tr("البريد الإلكتروني", "Email"),
                                keyboardType = KeyboardType.Email
                            )
                            AppField(
                                password,
                                { password = it },
                                tr("كلمة المرور", "Password"),
                                password = true
                            )

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy &&
                                    email.contains("@") &&
                                    email.contains(".") &&
                                    password.isNotBlank() &&
                                    (
                                        mode == "login" ||
                                            (
                                                fullName.trim().length >= 2 &&
                                                    password.length >= 10
                                                )
                                        ),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        message = ""
                                        try {
                                            if (mode == "register" &&
                                                password.length < 10
                                            ) {
                                                throw IOException(
                                                    tr(
                                                        "كلمة المرور يجب أن تكون 10 أحرف على الأقل.",
                                                        "Password must be at least 10 characters."
                                                    )
                                                )
                                            }

                                            if (mode == "register" &&
                                                fullName.trim().length < 2
                                            ) {
                                                throw IOException(
                                                    tr(
                                                        "اكتب الاسم الكامل بشكل صحيح.",
                                                        "Enter your full name."
                                                    )
                                                )
                                            }

                                            val payload = JSONObject()
                                                .put("email", email.trim())
                                                .put("password", password)

                                            if (mode == "register") {
                                                payload.put(
                                                    "full_name",
                                                    fullName.trim()
                                                )
                                            }

                                            val endpoint =
                                                if (mode == "login") {
                                                    "/v1/auth/login"
                                                } else {
                                                    "/v1/auth/register"
                                                }

                                            val raw = MarketAiApi.request(
                                                endpoint,
                                                method = "POST",
                                                payload = payload
                                            )

                                            val root = JSONObject(raw)
                                            val result =
                                                root.optJSONObject("data") ?: root

                                            val receivedToken =
                                                result.firstString(
                                                    "access_token",
                                                    "token"
                                                )

                                            if (receivedToken.isBlank()) {
                                                throw IOException(
                                                    tr(
                                                        "الخادم لم يُرجع رمز الدخول.",
                                                        "Server did not return an access token."
                                                    )
                                                )
                                            }

                                            SecureSession.save(
                                                context,
                                                receivedToken
                                            )
                                            token = receivedToken

                                            val user =
                                                result.optJSONObject("user")
                                                    ?: root.optJSONObject("user")

                                            userName = user?.firstString(
                                                "full_name",
                                                "name",
                                                "email"
                                            ).orEmpty().ifBlank { email.trim() }

                                            password = ""
                                            message = tr(
                                                "تم تسجيل الدخول بنجاح",
                                                "Signed in successfully"
                                            )
                                        } catch (error: Exception) {
                                            message = error.message ?: tr(
                                                "تعذر الاتصال بالخادم",
                                                "Could not connect to server"
                                            )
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
                                    enabled = !busy &&
                                        email.contains("@") &&
                                        email.contains("."),
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            message = ""
                                            try {
                                                val payload = JSONObject()
                                                    .put("email", email.trim())
                                                MarketAiApi.request(
                                                    "/v1/auth/password-reset/request",
                                                    method = "POST",
                                                    payload = payload
                                                )
                                                message = tr(
                                                    "إذا كان الحساب موجوداً فستصلك تعليمات الاستعادة.",
                                                    "If the account exists, reset instructions will be sent."
                                                )
                                            } catch (error: Exception) {
                                                message = error.message ?: tr(
                                                    "تعذر إرسال طلب الاستعادة. قد لا تكون خدمة البريد مهيأة على الخادم.",
                                                    "Reset request failed. Email may not be configured on the server."
                                                )
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                ) {
                                    Text(tr("نسيت كلمة المرور؟", "Forgot password?"))
                                }
                            }

                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                onClick = {
                                    mode =
                                        if (mode == "login") "register" else "login"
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
                                tr("أنشطتك التجارية", "Your businesses"),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (busy) {
                                CircularProgressIndicator(
                                    color = Color(0xFF51D6D0)
                                )
                            }

                            if (businesses.isEmpty()) {
                                Text(
                                    tr(
                                        "لا توجد أنشطة معروضة حالياً. أضف نشاطك التجاري من الأسفل.",
                                        "No businesses yet. Add one below."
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
                                businessName,
                                { businessName = it },
                                tr("اسم النشاط التجاري", "Business name")
                            )
                            AppField(
                                industry,
                                { industry = it },
                                tr("المجال أو التخصص", "Industry")
                            )
                            AppField(
                                country,
                                { country = it },
                                tr("الدولة", "Country")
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
                                                "/v1/businesses",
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
                                        } catch (error: Exception) {
                                            message = error.message ?: tr(
                                                "فشلت إضافة النشاط",
                                                "Could not add business"
                                            )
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
                                objective,
                                { objective = it },
                                tr(
                                    "ما الهدف من المنشور؟",
                                    "What is the post objective?"
                                ),
                                singleLine = false
                            )

                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy &&
                                    selectedBusiness.isNotBlank() &&
                                    objective.trim().length in 3..500,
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
                                                "/v1/ai/content/generate",
                                                method = "POST",
                                                token = token,
                                                payload = payload
                                            )

                                            output = extractGeneratedText(raw)
                                            if (output.isBlank()) output = raw

                                            message = tr(
                                                "تم استلام نتيجة التوليد",
                                                "Generation response received"
                                            )
                                        } catch (error: Exception) {
                                            message = error.message ?: tr(
                                                "تعذر توليد المحتوى",
                                                "Could not generate content"
                                            )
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
                                        val clipboard =
                                            context.getSystemService(
                                                Context.CLIPBOARD_SERVICE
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
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) {
                KeyboardType.Password
            } else {
                keyboardType
            }
        )
    )
}
