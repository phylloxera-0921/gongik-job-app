package kr.gongikjob.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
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

        web.addJavascriptInterface(new Phone(), "phoneApp");

        FrameLayout frame = new FrameLayout(this);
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

    /** 화면(index.html)이 앱에게 부탁할 수 있는 일. */
    private class Phone {

        /** 시계가 있는 맨 위와 맨 아래를 화면과 같은 색으로 칠한다. 색이 여러 개면 "#ffb8d3,#a9dcf7"처럼 온다. */
        @JavascriptInterface
        public void paint(String edges, boolean dark) {
            String[] names = edges.split(",");
            // 그라데이션은 색이 두 개 이상이어야 해서, 하나면 같은 색을 두 번 넣는다
            int[] colors = new int[Math.max(names.length, 2)];
            for (int i = 0; i < colors.length; i++) {
                colors[i] = Color.parseColor(names[Math.min(i, names.length - 1)].trim());
            }
            runOnUiThread(() -> paintEdges(colors, dark));
        }
    }

    @SuppressWarnings("deprecation")
    private void paintEdges(int[] colors, boolean dark) {
        getWindow().setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors));
        web.setBackgroundColor(colors[0]);
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(Color.TRANSPARENT); // 뒤에 칠한 색이 보이게
        }
        // 밝은 화면에서는 시계를 검게, 어두운 화면에서는 희게
        if (Build.VERSION.SDK_INT >= 30) {
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            if (Build.VERSION.SDK_INT >= 35) {
                mask |= WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            }
            getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : mask, mask);
        } else {
            View view = getWindow().getDecorView();
            int flags = view.getSystemUiVisibility();
            view.setSystemUiVisibility(dark
                    ? flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    : flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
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
