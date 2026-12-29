package kr.gongikjob.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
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

import org.json.JSONException;

import java.io.IOException;

/** 앱 안에 든 화면(assets/index.html)을 보여준다. 공고 파일(data/...)만 웹사이트에서 받는다. */
public class MainActivity extends Activity {

    private static final String SITE = "https://phylloxera-0921.github.io/gongik-job/";

    private WebView web;
    private Ads ads;
    private boolean bannerMoves; // 달력에서는 배너가 화면과 같이 올라간다
    private volatile String askedScope = ""; // 알림을 눌러서 열었으면 "central"이나 "local"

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
        ads = new Ads(this);
        frame.addView(web);
        if (ads.view() != null) {
            frame.addView(ads.view(), new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        }
        placeBanner("fixed");
        web.setOnScrollChangeListener((view, x, y, oldX, oldY) -> moveBanner());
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

        // 화면을 돌리거나 다크 모드가 바뀌어 다시 만들어진 때는 전에 누른 알림을 또 열지 않는다
        if (savedInstanceState == null) {
            rememberScope(getIntent());
        }
        web.loadUrl(SITE);
    }

    /** 앱이 떠 있을 때 알림을 누른 경우. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        rememberScope(intent);
        run("openFromAlert");
    }

    private void rememberScope(Intent intent) {
        // 최근 앱 목록에서 다시 연 것은 알림을 누른 것이 아니다
        boolean again = (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        String scope = again ? "" : intent.getStringExtra(Alerts.EXTRA_SCOPE);
        askedScope = "central".equals(scope) || "local".equals(scope) ? scope : "";
        if (!askedScope.isEmpty()) {
            Alerts.clear(this);
        }
    }

    /** 화면(index.html)에 있는 함수를 부른다. 아직 안 열렸으면 그냥 넘어간다. */
    private void run(String name) {
        web.evaluateJavascript("typeof " + name + " === 'function' && " + name + "()", null);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        run("showAlerts");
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
        try {
            Alerts.schedule(this);
        } catch (JSONException error) {
            Log.e("MainActivity", "알림 예약을 확인하지 못함", error);
        }
        Alerts.checkLater(this, true); // 앱을 열었어도 새 공고는 알린다. 봤는지 기억하지 못할 수 있다
        run("showAlerts");
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    /** 화면이 시계, 아래쪽 버튼, 키보드에 가려지지 않게 한다. */
    private static void avoidSystemBars(View frame, WindowInsets insets) {
        // 안드로이드 14까지는 시스템이 알아서 비켜 준다
        if (Build.VERSION.SDK_INT >= 35) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            frame.setPadding(bars.left, bars.top, bars.right, bars.bottom);
        }
    }

    @Override
    protected void onDestroy() {
        ads.close();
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

        /** 새 공고 알림 설정을 받는다. */
        @JavascriptInterface
        public void setAlerts(String settings) {
            Alerts.save(MainActivity.this, settings);
        }

        @JavascriptInterface
        public boolean alertsAllowed() {
            return Alerts.allowed(MainActivity.this);
        }

        /** 알림을 보내도 되는지 물어본다. 안드로이드 12까지는 묻지 않아도 된다. */
        @JavascriptInterface
        public void askAlerts() {
            if (Build.VERSION.SDK_INT >= 33 && !Alerts.allowed(MainActivity.this)) {
                runOnUiThread(() -> requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1));
            }
        }

        @JavascriptInterface
        public void openAlertSettings() {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }

        /** 설정의 "앱 버전"에 보여줄 값. */
        @JavascriptInterface
        public String version() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (PackageManager.NameNotFoundException error) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean hasAds() {
            return Ads.INCLUDED;
        }

        /** 배너를 둘 곳. fixed: 맨 위에 고정, moving: 화면을 내리면 같이 올라감, hidden: 숨김. */
        @JavascriptInterface
        public void setBanner(String place) {
            runOnUiThread(() -> placeBanner(place));
        }

        /** 알림을 눌러서 열었으면 그 알림이 중앙인지 지방인지. 한 번 알려주면 잊는다. */
        @JavascriptInterface
        public String takeScope() {
            String scope = askedScope;
            askedScope = "";
            return scope;
        }
    }

    private void placeBanner(String place) {
        if (ads.view() == null) {
            return;
        }
        bannerMoves = "moving".equals(place);
        ads.view().setVisibility("hidden".equals(place) ? View.GONE : View.VISIBLE);
        // 고정이면 화면을 배너 아래에서 시작하고, 움직일 때는 화면(index.html)이 맨 위를 배너만큼 비워 둔다
        int top = "fixed".equals(place) ? ads.height() : 0;
        FrameLayout.LayoutParams spot = (FrameLayout.LayoutParams) web.getLayoutParams();
        if (spot.topMargin != top) {
            spot.topMargin = top;
            web.setLayoutParams(spot);
        }
        moveBanner();
    }

    private void moveBanner() {
        if (ads.view() != null) {
            ads.view().setTranslationY(bannerMoves ? -Math.min(web.getScrollY(), ads.height()) : 0);
        }
    }

    @SuppressWarnings("deprecation")
    private void paintEdges(int[] colors, boolean dark) {
        getWindow().setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors));
        // 그라데이션이면 화면을 비치게 해서, 시계 부분부터 맨 아래까지 한 번에 이어지게 한다
        web.setBackgroundColor(colors[0] == colors[colors.length - 1] ? colors[0] : Color.TRANSPARENT);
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
