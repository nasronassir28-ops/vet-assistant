package com.vetassistant.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.vetassistant.app.core.Docx
import com.vetassistant.app.core.DocxHtml
import com.vetassistant.app.core.HtmlDoc
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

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

    private fun attrsFor(doc: HtmlDoc): PrintAttributes {
        val size = if (doc.landscape) PrintAttributes.MediaSize.ISO_A4.asLandscape() else PrintAttributes.MediaSize.ISO_A4
        return PrintAttributes.Builder().setMediaSize(size).setResolution(PrintAttributes.Resolution("pdf", "pdf", 600, 600))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build()
    }

    private fun load(act: Activity, doc: HtmlDoc, attach: Boolean = false, ready: (WebView) -> Unit) {
        val wv = WebView(act)
        if (attach) { wv.alpha = 0f; act.addContentView(wv, android.view.ViewGroup.LayoutParams(2, 2)) }
        wv.settings.javaScriptEnabled = true
        wv.settings.allowFileAccess = true
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) { view.postDelayed({ ready(view) }, 500) }
        }
        keep = wv
        wv.loadDataWithBaseURL("file:///android_asset/", doc.html, "text/html", "UTF-8", null)
    }

    /** يحوّل ملف Word إلى PDF داخل التطبيق (العربي مرسوم ومدمج بخط التطبيق) ثم يستدعي cb في الخيط الرئيسي. */
    fun makePdf(ctx: Context, bytes: ByteArray, name: String, cb: (File?) -> Unit) {
        val act = activityOf(ctx)
        if (act == null) { cb(null); return }
        try {
            val doc = DocxHtml(Docx.open(bytes)).render()
            val dir = File(ctx.cacheDir, "out").also { it.mkdirs() }
            val f = File(dir, name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_") + ".pdf")
            val fin = java.util.concurrent.atomic.AtomicBoolean(false)
            val h = android.os.Handler(android.os.Looper.getMainLooper())
            val finish = { r: File? -> if (fin.compareAndSet(false, true)) { (keep?.parent as? android.view.ViewGroup)?.removeView(keep); keep = null; cb(r) } }
            h.postDelayed({ finish(null) }, 25000)
            load(act, doc, true) { view ->
                try {
                    android.print.PdfPrint.write(view.createPrintDocumentAdapter(name), attrsFor(doc), f) { ok ->
                        h.post { finish(if (ok && f.length() > 0) f else null) }
                    }
                } catch (e: Exception) { finish(null) }
            }
        } catch (e: Exception) { cb(null) }
    }

    /** طباعة ملف PDF جاهز عبر نظام الطباعة. */
    fun printPdf(ctx: Context, f: File, title: String) {
        val act = activityOf(ctx) ?: return
        val pm = act.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(title, object : PrintDocumentAdapter() {
            override fun onLayout(o: PrintAttributes?, n: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, e: Bundle?) {
                if (c?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(PrintDocumentInfo.Builder(title).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build(), true)
            }
            override fun onWrite(p: Array<out PageRange>?, d: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) {
                try {
                    FileInputStream(f).use { i -> FileOutputStream(d.fileDescriptor).use { o -> i.copyTo(o) } }
                    cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) { cb.onWriteFailed(e.message) }
            }
        }, null)
    }

    fun printDocx(ctx: Context, bytes: ByteArray, title: String) {
        val act = activityOf(ctx) ?: throw IllegalStateException("تعذرت الطباعة من هذه الشاشة")
        val doc = DocxHtml(Docx.open(bytes)).render()
        load(act, doc) { view ->
            val pm = act.getSystemService(Context.PRINT_SERVICE) as PrintManager
            pm.print(title, view.createPrintDocumentAdapter(title), attrsFor(doc))
        }
    }
}
