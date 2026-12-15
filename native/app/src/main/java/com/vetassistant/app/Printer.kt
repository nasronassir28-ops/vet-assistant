package com.vetassistant.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.vetassistant.app.core.Docx
import com.vetassistant.app.core.DocxHtml

/**
 * الطباعة كما في التطبيق القديم: يُحوَّل ملف Word إلى صفحة HTML تُرسم داخل WebView ثم تُرسل لنظام الطباعة،
 * فيتكفّل أندرويد بوصل الحروف العربية بخطوطه (بدل الاعتماد على تطبيق طباعة يفتح docx بنفسه ويخطئ).
 */
object Printer {
    private var keep: WebView? = null

    private fun activityOf(c: Context): Activity? {
        var x: Context? = c
        while (x is ContextWrapper) { if (x is Activity) return x; x = x.baseContext }
        return null
    }

    fun printDocx(ctx: Context, bytes: ByteArray, title: String) {
        val act = activityOf(ctx) ?: throw IllegalStateException("تعذرت الطباعة من هذه الشاشة")
        val doc = DocxHtml(Docx.open(bytes)).render()
        val wv = WebView(act)
        wv.settings.javaScriptEnabled = false
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val pm = act.getSystemService(Context.PRINT_SERVICE) as PrintManager
                val size = if (doc.landscape) PrintAttributes.MediaSize.ISO_A4.asLandscape() else PrintAttributes.MediaSize.ISO_A4
                val attrs = PrintAttributes.Builder().setMediaSize(size).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build()
                pm.print(title, view.createPrintDocumentAdapter(title), attrs)
            }
        }
        keep = wv
        wv.loadDataWithBaseURL(null, doc.html, "text/html", "UTF-8", null)
    }
}
