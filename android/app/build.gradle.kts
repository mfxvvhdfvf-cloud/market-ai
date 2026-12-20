package com.marketai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

// ───────────────────────── الشبكة ─────────────────────────

object Api {

    private val baseUrl: String = BuildConfig.API_BASE_URL.trimEnd('/')

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** يصحّي السيرفر (Render المجاني ينام). أي رد من السيرفر يعني أنه صحى. */
    suspend fun wakeUp(
        maxAttempts: Int = 6,
        onAttempt: (Int) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        for (index in 0 until maxAttempts) {
            onAttempt(index + 1)
            try {
                val request = Request.Builder().url(baseUrl).get().build()
                client.newCall(request).execute().use { }
                return@withContext true
            } catch (e: IOException) {
                delay(3000L * (index + 1))
            }
        }
        false
    }

    /** طلب GET عام مع إعادة محاولة تلقائية. */
    suspend fun get(path: String, retries: Int = 3): String = withContext(Dispatchers.IO) {
        var lastError: IOException? = null
        for (index in 0 until retries) {
            try {
                val url = baseUrl + "/" + path.trimStart('/')
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("رمز الخطأ من السيرفر: ${response.code}")
                    }
                    return@withContext response.body?.string().orEmpty()
                }
            } catch (e: IOException) {
                lastError = e
                delay(2000L * (index + 1))
            }
        }
        throw lastError ?: IOException("فشل غير معروف")
    }

    fun friendlyError(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "انتهت مهلة الاتصال. السيرفر بطيء أو نايم، حاول مرة ثانية."
        is UnknownHostException -> "ما في اتصال بالإنترنت أو عنوان السيرفر غير صحيح."
        else -> e.message ?: "حدث خطأ غير متوقع."
    }
}

// ───────────────────────── الحالة ─────────────────────────

sealed class ConnectionState {
    data class Connecting(val attempt: Int) : ConnectionState()
    object Ready : ConnectionState()
    object Failed : ConnectionState()
}

// ───────────────────────── النشاط ─────────────────────────

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        AppRoot()
                    }
                }
            }
        }
    }
}

// ───────────────────────── الواجهة ─────────────────────────

@Composable
fun AppRoot() {
    var state by remember { mutableStateOf<ConnectionState>(ConnectionState.Connecting(1)) }
    var retryTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(retryTick) {
        state = ConnectionState.Connecting(1)
        val awake = Api.wakeUp { attempt -> state = ConnectionState.Connecting(attempt) }
        state = if (awake) ConnectionState.Ready else ConnectionState.Failed
    }

    when (val s = state) {
        is ConnectionState.Connecting -> LoadingScreen(s.attempt)
        is ConnectionState.Failed -> ErrorScreen(
            message = "تعذر الاتصال بالسيرفر. تأكد من الإنترنت ثم حاول مرة ثانية.",
            onRetry = { retryTick++ }
        )
        is ConnectionState.Ready -> HomeScreen()
    }
}

@Composable
fun LoadingScreen(attempt: Int) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(20.dp))
        Text("جاري الاتصال بالسيرفر...", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "قد يستغرق أول اتصال دقيقة لأن السيرفر يكون نايم (المحاولة $attempt)",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ErrorScreen(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text("إعادة المحاولة") }
    }
}

@Composable
fun HomeScreen() {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Market AI", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("متصل بالسيرفر ✅", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))

        Button(
            enabled = !loading,
            onClick = {
                scope.launch {
                    loading = true
                    error = null
                    try {
                        // غيّر "/" إلى مسار الـ API الحقيقي عندك مثل "api/market"
                        result = Api.get("/").take(500)
                    } catch (e: Exception) {
                        error = Api.friendlyError(e)
                    } finally {
                        loading = false
                    }
                }
            }
        ) {
            Text(if (loading) "جاري التحميل..." else "جلب البيانات")
        }

        Spacer(Modifier.height(16.dp))

        val currentError = error
        if (currentError != null) {
            Text(
                text = currentError,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
        if (result.isNotEmpty()) {
            Text(result, style = MaterialTheme.typography.bodySmall)
        }
    }
}
