package kr.gongikjob.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.IOException;

/** 앱 안에 든 화면(assets/index.html)을 보여준다. 공고 파일(data/...)만 웹사이트에서 받는다. */
public class MainActivity extends Activity {

    private static final String SITE = "https://phylloxera-0921.github.io/gongik-job/";

    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.background));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true); // 고른 분야와 NEW 표시를 기억하는 데 필요
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        web.setWebViewClient(new Client());

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(getColor(R.color.background));
        frame.addView(web);
        frame.setOnApplyWindowInsetsListener((view, insets) -> {
            avoidSystemBars(frame, insets);
            return insets;
        });
        setContentView(frame);

        // 안드로이드 13부터는 뒤로 버튼을 이렇게 받는다
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }

        web.loadUrl(SITE);
    }

    /** 안드로이드 12까지의 뒤로 버튼. 13부터는 위에서 따로 받으니 검사 경고를 끈다. */
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        goBack();
    }

    /** 화면 안에서 뒤로 갈 곳이 있으면 가고, 없으면 앱을 내린다. */
    private void goBack() {
        web.evaluateJavascript("typeof goBack === 'function' && goBack()", (moved) -> {
            if (!"true".equals(moved)) {
                moveTaskToBack(true);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    /** 화면이 시계, 아래쪽 버튼, 키보드에 가려지지 않게 한다. */
    private static void avoidSystemBars(FrameLayout frame, WindowInsets insets) {
        // 안드로이드 14까지는 시스템이 알아서 비켜 준다
        if (Build.VERSION.SDK_INT >= 35) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            frame.setPadding(bars.left, bars.top, bars.right, bars.bottom);
        }
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    private class Client extends WebViewClient {

        /** 첫 화면은 웹사이트 대신 앱 안에 든 파일로 연다. 나머지는 인터넷에서 받는다. */
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (!request.isForMainFrame() || !SITE.equals(request.getUrl().toString())) {
                return null;
            }
            try {
                return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
            } catch (IOException error) {
                return null;
            }
        }

        /** 공고 링크는 폰의 브라우저로 연다. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (SITE.equals(url.toString())) {
                return false;
            }
            if ("https".equals(url.getScheme()) || "http".equals(url.getScheme())) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (ActivityNotFoundException error) {
                    Toast.makeText(MainActivity.this, R.string.no_browser, Toast.LENGTH_LONG).show();
                }
            }
            return true;
        }
    }
}
