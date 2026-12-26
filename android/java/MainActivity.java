package ru.c0rel5.diary;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private static final int PICK = 1;
    private static final int SAVE = 2;
    private WebView web;
    private ValueCallback<Uri[]> chooser;
    private String pending;
    private boolean canBack;
    private Object backCallback;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = callback;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(i, PICK);
                } catch (ActivityNotFoundException e) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
    }

    private void back(String call) {
        web.evaluateJavascript("window.appBack&&appBack." + call, null);
    }

    // Android 8-12: обычная кнопка «назад»
    @Override
    public void onBackPressed() {
        if (canBack) back("go()");
        else super.onBackPressed();
    }

    // Android 13+: перехватываем «назад» только когда есть куда возвращаться
    private void setCanBack(boolean value) {
        canBack = value;
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
        if (value && backCallback == null) {
            OnBackInvokedCallback c = Build.VERSION.SDK_INT >= 34 ? new Predictive() : new OnBackInvokedCallback() {
                public void onBackInvoked() {
                    back("go()");
                }
            };
            d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, c);
            backCallback = c;
        } else if (!value && backCallback != null) {
            d.unregisterOnBackInvokedCallback((OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
    }

    // Android 14+: страница двигается вслед за пальцем
    private class Predictive implements OnBackAnimationCallback {
        @Override
        public void onBackStarted(BackEvent e) {
            onBackProgressed(e);
        }

        @Override
        public void onBackProgressed(BackEvent e) {
            back("progress(" + e.getProgress() + "," + (e.getSwipeEdge() == BackEvent.EDGE_LEFT) + ")");
        }

        @Override
        public void onBackCancelled() {
            back("cancel()");
        }

        @Override
        public void onBackInvoked() {
            back("go()");
        }
    }

    @Override
    protected void onPause() {
        web.evaluateJavascript("Object.keys(timers).forEach(write)", null);
        super.onPause();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            chooser = null;
        } else if (request == SAVE && result == RESULT_OK && data != null && pending != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                out.write(pending.getBytes("UTF-8"));
                Toast.makeText(this, "Копия сохранена", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось сохранить копию", Toast.LENGTH_LONG).show();
            }
            pending = null;
        }
    }

    private class Bridge {
        @JavascriptInterface
        public void canBack(final boolean value) {
            runOnUiThread(new Runnable() {
                public void run() {
                    setCanBack(value);
                }
            });
        }

        @JavascriptInterface
        public void bars(final String color, final boolean light) {
            runOnUiThread(new Runnable() {
                public void run() {
                    int c = Color.parseColor(color);
                    getWindow().setStatusBarColor(c);
                    getWindow().setNavigationBarColor(c);
                    web.setBackgroundColor(c);
                    View v = getWindow().getDecorView();
                    int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    int flags = v.getSystemUiVisibility();
                    v.setSystemUiVisibility(light ? flags | mask : flags & ~mask);
                }
            });
        }

        @JavascriptInterface
        public void save(final String name, final String json) {
            runOnUiThread(new Runnable() {
                public void run() {
                    pending = json;
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_TITLE, name);
                    startActivityForResult(i, SAVE);
                }
            });
        }

        @JavascriptInterface
        public void print() {
            runOnUiThread(new Runnable() {
                public void run() {
                    PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                    pm.print("Ежедневник", web.createPrintDocumentAdapter("diary"), new PrintAttributes.Builder().build());
                }
            });
        }
    }
}
