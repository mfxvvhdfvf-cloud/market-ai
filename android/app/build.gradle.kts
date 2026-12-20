package com.marketai.app

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlin.concurrent.thread

// ───────────────────────── الشبكة ─────────────────────────

object Api {
    const val BASE_URL = "https://market-ai-5vid.onrender.com"
    private const val TIMEOUT_MS = 60_000

    /** يرجع (رمز الاستجابة، النص). */
    private fun request(path: String): Pair<Int, String> {
        val url = URL(BASE_URL.trimEnd('/') + "/" + path.trimStart('/'))
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to body
        } finally {
            conn.disconnect()
        }
    }

    /** يصحّي السيرفر (Render المجاني ينام). أي رد يعني أنه صحى. */
    fun wakeUp(maxAttempts: Int = 6, onAttempt: (Int) -> Unit): Boolean {
        for (i in 1..maxAttempts) {
            onAttempt(i)
            try {
                request("/")
                return true
            } catch (e: IOException) {
                Thread.sleep(3000L * i)
            }
        }
        return false
    }

    /** طلب GET مع إعادة محاولة تلقائية. */
    fun get(path: String, retries: Int = 3): String {
        var last: Exception? = null
        for (i in 1..retries) {
            try {
                val (code, body) = request(path)
                if (code in 200..299) return body
                last = IOException("رمز الخطأ من السيرفر: $code")
            } catch (e: IOException) {
                last = e
            }
            Thread.sleep(2000L * i)
        }
        throw last ?: IOException("فشل غير معروف")
    }

    fun friendlyError(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "انتهت مهلة الاتصال. السيرفر بطيء أو نايم، حاول مرة ثانية."
        is UnknownHostException -> "ما في اتصال بالإنترنت أو عنوان السيرفر غير صحيح."
        else -> e.message ?: "حدث خطأ غير متوقع."
    }
}

// ───────────────────────── النشاط ─────────────────────────

class MainActivity : Activity() {

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        setContentView(root)

        connect()
    }

    // ───────────── الاتصال بالسيرفر ─────────────

    private fun connect() {
        showLoading(1)
        thread {
            val awake = Api.wakeUp { attempt -> ui { showLoading(attempt) } }
            ui { if (awake) showHome() else showError() }
        }
    }

    // ───────────── الشاشات ─────────────

    private fun showLoading(attempt: Int) {
        root.removeAllViews()
        root.addView(ProgressBar(this))
        root.addView(label("جاري الاتصال بالسيرفر...", 18f, bold = true, top = 20))
        root.addView(
            label(
                "قد يستغرق أول اتصال دقيقة لأن السيرفر يكون نايم (المحاولة $attempt)",
                13f, top = 8
            )
        )
    }

    private fun showError() {
        root.removeAllViews()
        root.addView(
            label(
                "تعذر الاتصال بالسيرفر. تأكد من الإنترنت ثم حاول مرة ثانية.",
                16f, color = Color.RED
            )
        )
        root.addView(Button(this).apply {
            text = "إعادة المحاولة"
            setOnClickListener { connect() }
        })
    }

    private fun showHome() {
        root.removeAllViews()

        val resultView = label("", 13f, top = 16)
        val errorView = label("", 14f, color = Color.RED, top = 16)
        val button = Button(this).apply { text = "جلب البيانات" }

        button.setOnClickListener {
            button.isEnabled = false
            button.text = "جاري التحميل..."
            errorView.text = ""
            resultView.text = ""
            thread {
                try {
                    // غيّر "/" إلى مسار الـ API الحقيقي مثل "api/market"
                    val data = Api.get("/").take(1000)
                    ui { resultView.text = data }
                } catch (e: Exception) {
                    ui { errorView.text = Api.friendlyError(e) }
                } finally {
                    ui {
                        button.isEnabled = true
                        button.text = "جلب البيانات"
                    }
                }
            }
        }

        root.addView(label("Market AI", 24f, bold = true))
        root.addView(label("متصل بالسيرفر ✅", 14f, top = 8))
        root.addView(button)
        root.addView(errorView)
        root.addView(ScrollView(this).apply { addView(resultView) })
    }

    // ───────────── أدوات مساعدة ─────────────

    private fun ui(block: () -> Unit) {
        runOnUiThread { if (!isFinishing) block() }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(
        text: String,
        size: Float,
        bold: Boolean = false,
        color: Int = Color.BLACK,
        top: Int = 0
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(top) }
    }
}
