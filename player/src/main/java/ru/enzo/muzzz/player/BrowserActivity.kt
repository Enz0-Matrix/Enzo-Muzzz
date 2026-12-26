package ru.enzo.muzzz.player

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONTokener

/**
 * A plain browser for pages that only open for a person. The user browses, passes any check and
 * starts the player of the site; audio files the page links to or loads are collected.
 */
class BrowserActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var save: Button
    private val found = LinkedHashSet<String>()

    /** Protected streaming services are not a source for saving. */
    private fun excluded(url: String?) = Uri.parse(url ?: "").host?.contains("yandex") == true

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url.toString()
                if (PageAudio.isAudioFile(url)) runOnUiThread { add(listOf(url)) }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.url.scheme != "https" && request.url.scheme != "http"
            override fun onPageFinished(view: WebView, url: String) = scan()
        }
        save = Button(this).apply {
            isAllCaps = false
            setOnClickListener { finishWithResult() }
        }
        val again = Button(this).apply {
            text = "Искать ещё раз"
            isAllCaps = false
            setOnClickListener { scan() }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(LinearLayout(this@BrowserActivity).apply {
                addView(save, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
                addView(again, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
            addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        add(emptyList())
        web.loadUrl(intent.getStringExtra(URL)!!)
    }

    private fun scan() {
        val address = web.url ?: return
        web.evaluateJavascript("document.documentElement.outerHTML") { json ->
            val html = runCatching { JSONTokener(json).nextValue() as String }.getOrNull() ?: return@evaluateJavascript
            add(PageAudio.links(address, html))
        }
    }

    private fun add(urls: List<String>) {
        if (!excluded(web.url)) found += urls.filterNot { excluded(it) }
        save.text = if (found.isEmpty()) "Аудио пока не видно" else "Сохранить найденное: ${found.size}"
    }

    private fun finishWithResult() {
        if (found.isEmpty()) {
            Toast.makeText(this, "Включи на странице плеер и нажми «Искать ещё раз»", Toast.LENGTH_LONG).show()
            return
        }
        setResult(RESULT_OK, intent.putExtra(TITLE, web.title).putStringArrayListExtra(LINKS, ArrayList(found)))
        finish()
    }

    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    companion object {
        const val URL = "url"
        const val TITLE = "title"
        const val LINKS = "links"
    }
}
