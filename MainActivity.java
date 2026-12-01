package com.vetassistant.app;

import android.content.Context;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private WebView printView;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getBridge().getWebView().addJavascriptInterface(new PrintBridge(), "AndroidPrint");

        // زر الرجوع: يمرَّر إلى التطبيق. إن عالجه (أغلق نافذة أو رجع صفحة) لا نفعل شيئا،
        // وإن كان المستخدم في الصفحة الرئيسية نغلق التطبيق.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                final WebView wv = getBridge().getWebView();
                wv.evaluateJavascript(
                    "(function(){try{return window.__vetBack?window.__vetBack():false}catch(e){return false}})()",
                    new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            if (!"true".equals(value)) {
                                finish();
                            }
                        }
                    });
            }
        });
    }

    class PrintBridge {
        @JavascriptInterface
        public void printHtml(final String html, final String title) {
            doPrint(html, title, false);
        }

        @JavascriptInterface
        public void printHtmlO(final String html, final String title, final boolean landscape) {
            doPrint(html, title, landscape);
        }

        private void doPrint(final String html, final String title, final boolean landscape) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    printView = new WebView(MainActivity.this);
                    printView.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                            PrintDocumentAdapter adapter = view.createPrintDocumentAdapter(title);
                            PrintAttributes.MediaSize size = landscape
                                ? PrintAttributes.MediaSize.ISO_A4.asLandscape()
                                : PrintAttributes.MediaSize.ISO_A4;
                            PrintAttributes attrs = new PrintAttributes.Builder()
                                .setMediaSize(size)
                                .setMinMargins(new PrintAttributes.Margins(472, 472, 472, 472))
                                .build();
                            pm.print(title, adapter, attrs);
                        }
                    });
                    printView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
                }
            });
        }
    }
}
