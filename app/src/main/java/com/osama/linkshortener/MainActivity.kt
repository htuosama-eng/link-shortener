package com.osama.linkshortener

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var etUrl: EditText
    private lateinit var etAlias: EditText
    private lateinit var tvStatus: TextView
    private lateinit var resultCard: View
    private lateinit var tvShort: TextView
    private lateinit var btnShorten: Button
    private lateinit var historyContainer: LinearLayout
    private lateinit var tvHistoryEmpty: TextView
    private var currentShort: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etUrl = findViewById(R.id.etUrl)
        etAlias = findViewById(R.id.etAlias)
        tvStatus = findViewById(R.id.tvStatus)
        resultCard = findViewById(R.id.resultCard)
        tvShort = findViewById(R.id.tvShort)
        btnShorten = findViewById(R.id.btnShorten)
        historyContainer = findViewById(R.id.historyContainer)
        tvHistoryEmpty = findViewById(R.id.tvHistoryEmpty)

        findViewById<Button>(R.id.btnPaste).setOnClickListener { pasteFromClipboard() }
        btnShorten.setOnClickListener { onShortenClicked() }
        findViewById<Button>(R.id.btnCopy).setOnClickListener { copyText(currentShort) }
        findViewById<Button>(R.id.btnShare).setOnClickListener { shareText(currentShort) }
        findViewById<Button>(R.id.btnOpen).setOnClickListener { openUrl(currentShort) }
        findViewById<Button>(R.id.btnClearAll).setOnClickListener {
            HistoryStore.clear(this)
            refreshHistory()
            toast(getString(R.string.history_cleared))
        }
        refreshHistory()
    }

    private fun onShortenClicked() {
        val raw = etUrl.text.toString().trim()
        if (raw.isEmpty()) {
            tvStatus.text = getString(R.string.err_empty_url)
            return
        }
        val normalized = normalizeUrl(raw)
        if (normalized == null) {
            tvStatus.text = getString(R.string.err_bad_url)
            return
        }
        val alias = etAlias.text.toString().trim()
        if (alias.isNotEmpty() && !alias.matches(Regex("[A-Za-z0-9_]{5,30}"))) {
            tvStatus.text = getString(R.string.err_alias)
            return
        }
        // إن كان الرابط مختصراً من قبل: أظهر المحفوظ ولا تختصره مجدداً
        val existing = HistoryStore.findByLong(this, normalized)
        if (existing != null) {
            currentShort = existing.shortUrl
            showResult(existing.shortUrl)
            tvStatus.text = getString(R.string.err_duplicate)
            return
        }
        shortenOnline(normalized, alias)
    }

    private fun shortenOnline(longUrl: String, alias: String) {
        setBusy(true)
        tvStatus.text = getString(R.string.shortening)
        Thread {
            var result: String? = null
            var error: String? = null
            try {
                val sb = StringBuilder("https://is.gd/create.php?format=simple&url=")
                sb.append(URLEncoder.encode(longUrl, "UTF-8"))
                if (alias.isNotEmpty()) {
                    sb.append("&shorturl=").append(URLEncoder.encode(alias, "UTF-8"))
                }
                val conn = URL(sb.toString()).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.requestMethod = "GET"
                val code = conn.responseCode
                val body = try {
                    conn.inputStream.bufferedReader().readText().trim()
                } catch (_: Exception) {
                    conn.errorStream?.bufferedReader()?.readText()?.trim() ?: ""
                }
                conn.disconnect()
                if (code == 200 && body.startsWith("https://is.gd/")) {
                    result = body
                } else {
                    error = body
                }
            } catch (_: Exception) {
                error = null
            }
            runOnUiThread {
                setBusy(false)
                if (result != null) {
                    HistoryStore.add(
                        this,
                        HistoryStore.Entry(result, longUrl, System.currentTimeMillis())
                    )
                    currentShort = result
                    showResult(result)
                    tvStatus.text = ""
                    refreshHistory()
                } else {
                    tvStatus.text = when {
                        error == null -> getString(R.string.err_no_net)
                        error.contains("already exists", ignoreCase = true) -> getString(R.string.err_alias_taken)
                        error.contains("at least 5 characters", ignoreCase = true) -> getString(R.string.err_alias_short)
                        error.contains("only contain", ignoreCase = true) -> getString(R.string.err_alias)
                        error.contains("valid URL", ignoreCase = true) -> getString(R.string.err_bad_url)
                        else -> getString(R.string.err_generic)
                    }
                }
            }
        }.start()
    }

    private fun showResult(shortUrl: String) {
        tvShort.text = shortUrl
        resultCard.visibility = View.VISIBLE
    }

    private fun setBusy(busy: Boolean) {
        btnShorten.isEnabled = !busy
        btnShorten.text = if (busy) getString(R.string.shortening) else getString(R.string.shorten)
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
        if (text.isNullOrEmpty()) {
            toast(getString(R.string.clipboard_empty))
        } else {
            etUrl.setText(text)
            etUrl.setSelection(etUrl.text.length)
        }
    }

    private fun copyText(text: String) {
        if (text.isEmpty()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("short link", text))
        toast(getString(R.string.copied))
    }

    private fun shareText(text: String) {
        if (text.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_title)))
    }

    private fun openUrl(url: String) {
        if (url.isEmpty()) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast(getString(R.string.err_generic))
        }
    }

    private fun refreshHistory() {
        historyContainer.removeAllViews()
        val items = HistoryStore.load(this)
        tvHistoryEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        val inflater = LayoutInflater.from(this)
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        for (entry in items) {
            val row = inflater.inflate(R.layout.row_history, historyContainer, false)
            row.findViewById<TextView>(R.id.tvRowShort).text = entry.shortUrl
            row.findViewById<TextView>(R.id.tvRowLong).text = entry.longUrl
            row.findViewById<TextView>(R.id.tvRowDate).text = dateFmt.format(Date(entry.time))
            row.findViewById<Button>(R.id.btnRowCopy).setOnClickListener { copyText(entry.shortUrl) }
            row.findViewById<Button>(R.id.btnRowDelete).setOnClickListener {
                HistoryStore.delete(this, entry)
                refreshHistory()
                toast(getString(R.string.deleted))
            }
            row.setOnClickListener { copyText(entry.shortUrl) }
            historyContainer.addView(row)
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** يوحّد شكل الرابط للمقارنة وكشف التكرار: مخطط ومضيف بأحرف صغيرة وبدون / زائدة. */
    private fun normalizeUrl(raw: String): String? {
        var u = raw.trim()
        if (u.isEmpty()) return null
        if (!u.contains("://")) u = "https://$u"
        return try {
            val url = URL(u)
            val host = url.host.lowercase(Locale.US)
            if (!host.contains(".")) return null
            val scheme = url.protocol.lowercase(Locale.US)
            var path = url.path ?: ""
            while (path.length > 1 && path.endsWith("/")) path = path.dropLast(1)
            val portPart = if (url.port != -1 && url.port != url.defaultPort) ":${url.port}" else ""
            val queryPart = if (!url.query.isNullOrEmpty()) "?${url.query}" else ""
            "$scheme://$host$portPart$path$queryPart"
        } catch (_: Exception) {
            null
        }
    }
}
