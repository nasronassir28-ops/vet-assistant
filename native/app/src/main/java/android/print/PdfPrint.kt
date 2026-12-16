package android.print

import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.File

/** يكتب مخرجات PrintDocumentAdapter (من WebView) في ملف PDF؛ يجب أن يكون في حزمة android.print للوصول لمنشئات الـcallbacks. */
object PdfPrint {
    fun write(adapter: PrintDocumentAdapter, attrs: PrintAttributes, out: File, done0: (Boolean) -> Unit) {
        val done: (Boolean) -> Unit = { ok -> try { adapter.onFinish() } catch (e: Exception) { }; done0(ok) }
        try {
            adapter.onStart()
            adapter.onLayout(null, attrs, CancellationSignal(), object : PrintDocumentAdapter.LayoutResultCallback() {
                override fun onLayoutFinished(info: PrintDocumentInfo?, changed: Boolean) {
                    try {
                        val pfd = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
                        adapter.onWrite(arrayOf(PageRange.ALL_PAGES), pfd, CancellationSignal(), object : PrintDocumentAdapter.WriteResultCallback() {
                            override fun onWriteFinished(pages: Array<out PageRange>?) { try { pfd.close() } catch (e: Exception) { }; done(true) }
                            override fun onWriteFailed(error: CharSequence?) { try { pfd.close() } catch (e: Exception) { }; done(false) }
                        })
                    } catch (e: Exception) { done(false) }
                }
                override fun onLayoutFailed(error: CharSequence?) { done(false) }
            }, null)
        } catch (e: Exception) { done(false) }
    }
}
