package com.marketai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MarketAiApp()
        }
    }
}

private data class BusinessItem(
    val id: String,
    val name: String,
    val industry: String,
    val country: String
)

private object MarketAiApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun request(
        path: String,
        method: String = "GET",
        token: String? = null,
        payload: JSONObject? = null
    ): String {
        val base = BuildConfig.API_BASE_URL.trimEnd('/')

        if (base.contains("YOUR-BACKEND-URL")) {
            throw IOException("API URL is not configured")
        }

        val builder = Request.Builder().url("$base$path")

        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }

        when (method) {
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
                val detail = runCatching {
                    JSONObject(body).optString("detail")
                }.getOrNull()

                throw IOException(
                    detail?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}"
                )
            }

            return body
        }
    }
}

@Composable
fun MarketAiApp() {

    val background = Color(0xFF080D19)

    // تعريف اللغة هنا قبل استخدامها في اتجاه الشاشة
    var language by remember { mutableStateOf("ar") }
    val isArabic = language == "ar"

    CompositionLocalProvider(
        LocalLayoutDirection provides
            if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {

        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Color(0xFF51D6D0),
                background = background,
                surface = Color(0xFF111A2B)
            )
        ) {

            var mode by remember { mutableStateOf("login") }
            var token by remember { mutableStateOf("") }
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

            val businesses = remember {
                mutableStateListOf<BusinessItem>()
            }

            val scope = rememberCoroutineScope()

            fun tr(ar: String, en: String): String {
                return if (isArabic) ar else en
            }

            suspend fun loadBusinesses() {
                val raw = withContext(Dispatchers.IO) {
                    MarketAiApi.request(
                        "/v1/businesses",
                        token = token
                    )
                }

                val array = JSONArray(raw)
                businesses.clear()

                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)

                    businesses.add(
                        BusinessItem(
                            item.getString("id"),
                            item.getString("name"),
                            item.getString("industry"),
                            item.getString("country")
                        )
                    )
                }

                if (selectedBusiness.isBlank() && businesses.isNotEmpty()) {
                    selectedBusiness = businesses.first().id
                }
            }

            LaunchedEffect(token) {
                if (token.isNotBlank()) {
                    runCatching {
                        loadBusinesses()
                    }.onFailure {
                        message = it.message
                            ?: tr("تعذر تحميل الشركات", "Could not load businesses")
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
                                background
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
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    OutlinedButton(
                        onClick = {
                            language = if (isArabic) "en" else "ar"
                        }
                    ) {
                        Text(
                            if (isArabic) "English" else "العربية"
                        )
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
                        "أنشئ حضورك التجاري، وأدر شركاتك، وولّد محتوى تسويقياً من مساحة واحدة.",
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
                        shape = RoundedCornerShape(20.dp)
                    ) {

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {

                            Text(
                                tr(
                                    if (mode == "login") "تسجيل الدخول" else "إنشاء حساب جديد",
                                    if (mode == "login") "Sign in" else "Create account"
                                ),
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (mode == "register") {
                                Field(
                                    fullName,
                                    { fullName = it },
                                    tr("الاسم الكامل", "Full name")
                                )
                            }

                            Field(
                                email,
                                { email = it },
                                tr("البريد الإلكتروني", "Email")
                            )

                            Field(
                                password,
                                { password = it },
                                tr(
                                    "كلمة المرور (10 أحرف على الأقل)",
                                    "Password (10+ characters)"
                                ),
                                password = true
                            )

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

                                            val endpoint =
                                                if (mode == "login") {
                                                    "/v1/auth/login"
                                                } else {
                                                    "/v1/auth/register"
                                                }

                                            val raw = withContext(Dispatchers.IO) {
                                                MarketAiApi.request(
                                                    endpoint,
                                                    "POST",
                                                    payload = payload
                                                )
                                            }

                                            val result = JSONObject(raw)

                                            token = result.getString("access_token")

                                            userName = result
                                                .getJSONObject("user")
                                                .optString("full_name", email)

                                            message = tr(
                                                "تم تسجيل الدخول بنجاح",
                                                "Signed in successfully"
                                            )

                                            password = ""

                                        } catch (error: Exception) {
                                            message = error.message
                                                ?: tr(
                                                    "تعذر الاتصال بالخادم",
                                                    "Could not connect to the server"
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
                                    enabled = !busy && email.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        scope.launch {
                                            busy = true

                                            try {
                                                val body = JSONObject()
                                                    .put("email", email.trim())

                                                val raw = withContext(Dispatchers.IO) {
                                                    MarketAiApi.request(
                                                        "/v1/auth/password-reset/request",
                                                        "POST",
                                                        payload = body
                                                    )
                                                }

                                                message = JSONObject(raw).optString(
                                                    "message",
                                                    tr(
                                                        "إذا كان الحساب موجوداً فستصلك تعليمات الاستعادة.",
                                                        "If the account exists, reset instructions have been sent."
                                                    )
                                                )

                                            } catch (error: Exception) {
                                                message = error.message
                                                    ?: tr(
                                                        "تعذر إرسال رابط الاستعادة",
                                                        "Could not send reset instructions"
                                                    )
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        tr(
                                            "نسيت كلمة المرور؟ أرسل تعليمات الاستعادة",
                                            "Forgot password? Send reset instructions"
                                        )
                                    )
                                }
                            }

                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    mode = if (mode == "login") {
                                        "register"
                                    } else {
                                        "login"
                                    }
                                }
                            ) {
                                Text(
                                    if (mode == "login") {
                                        tr(
                                            "إنشاء حساب جديد",
                                            "Create an account"
                                        )
                                    } else {
                                        tr(
                                            "لدي حساب بالفعل",
                                            "I already have an account"
                                        )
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
                        shape = RoundedCornerShape(20.dp)
                    ) {

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                        userName,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        token = ""
                                        businesses.clear()
                                        selectedBusiness = ""
                                        output = ""
                                    }
                                ) {
                                    Text(tr("خروج", "Sign out"))
                                }
                            }

                            Text(
                                tr("شركاتك", "Your businesses"),
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (businesses.isEmpty()) {
                                Text(
                                    tr(
                                        "أضف نشاطك التجاري للبدء.",
                                        "Add your business to get started."
                                    ),
                                    color = Color(0xFFB7C1D4)
                                )
                            }

                            businesses.forEach { item ->
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        selectedBusiness = item.id
                                    }
                                ) {
                                    Text(
                                        (if (selectedBusiness == item.id) "✓  " else "") +
                                            item.name + " · " + item.industry
                                    )
                                }
                            }

                            Text(
                                tr("إضافة نشاط تجاري", "Add a business"),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )

                            Field(
                                businessName,
                                { businessName = it },
                                tr("اسم النشاط", "Business name")
                            )

                            Field(
                                industry,
                                { industry = it },
                                tr("المجال", "Industry")
                            )

                            Field(
                                country,
                                { country = it },
                                tr("الدولة", "Country")
                            )

                            Button(
                                enabled = !busy &&
                                    businessName.isNotBlank() &&
                                    industry.isNotBlank() &&
                                    country.isNotBlank(),

                                modifier = Modifier.fillMaxWidth(),

                                onClick = {
                                    scope.launch {
                                        busy = true

                                        try {
                                            val body = JSONObject()
                                                .put("name", businessName.trim())
                                                .put("industry", industry.trim())
                                                .put("country", country.trim())
                                                .put("preferred_language", language)

                                            withContext(Dispatchers.IO) {
                                                MarketAiApi.request(
                                                    "/v1/businesses",
                                                    "POST",
                                                    token,
                                                    body
                                                )
                                            }

                                            businessName = ""
                                            industry = ""
                                            country = ""

                                            loadBusinesses()

                                            message = tr(
                                                "تمت إضافة النشاط",
                                                "Business created"
                                            )

                                        } catch (error: Exception) {
                                            message = error.message ?: "Request failed"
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
                        shape = RoundedCornerShape(20.dp)
                    ) {

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {

                            Text(
                                tr(
                                    "استوديو المحتوى بالذكاء الاصطناعي",
                                    "AI Content Studio"
                                ),
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Field(
                                objective,
                                { objective = it },
                                tr(
                                    "ما الهدف من المنشور؟",
                                    "What is the post objective?"
                                )
                            )

                            Button(
                                enabled = !busy &&
                                    selectedBusiness.isNotBlank() &&
                                    objective.length >= 3,

                                modifier = Modifier.fillMaxWidth(),

                                onClick = {
                                    scope.launch {
                                        busy = true
                                        output = ""

                                        try {
                                            val body = JSONObject()
                                                .put("business_id", selectedBusiness)
                                                .put("platform", "instagram")
                                                .put("objective", objective)
                                                .put("tone", "professional")
                                                .put("language", language)

                                            val raw = withContext(Dispatchers.IO) {
                                                MarketAiApi.request(
                                                    "/v1/ai/content/generate",
                                                    "POST",
                                                    token,
                                                    body
                                                )
                                            }

                                            output = JSONObject(raw)
                                                .optString("content")

                                            message = tr(
                                                "تم إنشاء المحتوى",
                                                "Content generated"
                                            )

                                        } catch (error: Exception) {
                                            message = error.message
                                                ?: "Request failed"
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                            ) {
                                Text(
                                    if (busy) {
                                        tr("جارٍ التنفيذ...", "Working...")
                                    } else {
                                        tr(
                                            "إنشاء محتوى Instagram",
                                            "Generate Instagram content"
                                        )
                                    }
                                )
                            }

                            if (output.isNotBlank()) {
                                Text(
                                    output,
                                    color = Color.White,
                                    lineHeight = 24.sp
                                )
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

                Spacer(Modifier.height(16.dp))

                Text(
                    "MARKET AI · ${BuildConfig.API_BASE_URL}",
                    color = Color(0xFF7F8CA5),
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = if (password) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        }
    )
}
