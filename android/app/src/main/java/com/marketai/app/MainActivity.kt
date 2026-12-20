package com.marketai.app

import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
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
import android.security.keystore.KeyProperties.BLOCK_MODE_GCM
import android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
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

    fun save(context: android.content.Context, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getKey())

        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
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
        } catch (_: Exception) {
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

        if (base.isBlank() || base.contains("YOUR-BACKEND-URL")) {
            throw IOException("رابط الخادم غير مضبوط في إعدادات التطبيق")
        }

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
                val message = try {
                    val json = JSONObject(body)
                    json.optString("detail").takeIf { it.isNotBlank() }
                        ?: json.optString("message").takeIf { it.isNotBlank() }
                        ?: "تعذر تنفيذ الطلب (HTTP ${response.code})"
                } catch (_: Exception) {
                    "تعذر تنفيذ الطلب (HTTP ${response.code})"
                }
                throw ApiException(response.code, message)
            }

            body
        }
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
    } catch (_: Exception) {
        raw.takeIf { it.isNotBlank() && !it.trim().startsWith("{") }
            ?: ""
    }
}
