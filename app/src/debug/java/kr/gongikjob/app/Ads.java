package kr.gongikjob.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.android.libraries.ads.mobile.sdk.MobileAds;
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest;
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError;
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError;
import com.google.android.libraries.ads.mobile.sdk.common.PreloadCallback;
import com.google.android.libraries.ads.mobile.sdk.common.PreloadConfiguration;
import com.google.android.libraries.ads.mobile.sdk.common.ResponseInfo;
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig;
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd;
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback;
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdPreloader;

import java.time.LocalDate;
import java.time.ZoneId;

/** 하루에 한 번 나오는 전체 화면 광고. 시험용 앱에만 들어간다. */
final class Ads {

    static final boolean INCLUDED = true;

    private static final String TAG = "Ads";
    // 구글이 공개한 시험용 번호. 진짜 번호로 시험하면 계정이 정지될 수 있으니 시험용 앱에서는 바꾸지 않는다
    private static final String APP_ID = "ca-app-pub-3940256099942544~3347511713";
    private static final String AD_ID = "ca-app-pub-3940256099942544/1033173712";

    private static boolean started;
    private static volatile boolean initialized;

    private Ads() {
    }

    private static SharedPreferences saved(Context context) {
        return context.getSharedPreferences("ads", Context.MODE_PRIVATE);
    }

    private static String today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul")).toString();
    }

    private static boolean shownToday(Context context) {
        return today().equals(saved(context).getString("day", ""));
    }

    /** 광고를 미리 받아 둔다. 오늘 이미 나왔으면 아무것도 하지 않는다. */
    static synchronized void start(Context context) {
        if (started || shownToday(context)) {
            return;
        }
        started = true;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            if (!initialized) {
                MobileAds.initialize(app, new InitializationConfig.Builder(APP_ID).build());
                initialized = true;
            }
            PreloadConfiguration one = new PreloadConfiguration(new AdRequest.Builder(AD_ID).build(), 1);
            InterstitialAdPreloader.start(AD_ID, one, new PreloadCallback() {
                @Override
                public void onAdPreloaded(String id, ResponseInfo info) {
                    Log.i(TAG, "광고를 받아 둠");
                }

                @Override
                public void onAdFailedToPreload(String id, LoadAdError error) {
                    Log.w(TAG, "광고를 받지 못함: " + error.getMessage());
                }
            });
        }).start();
    }

    /** 받아 둔 광고가 있고, 오늘 아직 안 나왔는지. */
    static boolean ready(Context context) {
        return initialized && !shownToday(context) && InterstitialAdPreloader.isAdAvailable(AD_ID);
    }

    /** 광고를 보여준다. 광고가 떴거나 못 떴으면 done을 부른다. */
    static void show(Activity activity, Runnable done) {
        InterstitialAd ad = ready(activity) ? InterstitialAdPreloader.pollAd(AD_ID) : null;
        if (ad == null) {
            done.run();
            return;
        }
        Context app = activity.getApplicationContext();
        ad.setAdEventCallback(new InterstitialAdEventCallback() {
            @Override
            public void onAdShowedFullScreenContent() {
                Log.i(TAG, "광고가 나옴");
                saved(app).edit().putString("day", today()).apply();
                stop();
                done.run();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(FullScreenContentError error) {
                Log.w(TAG, "광고를 보여주지 못함: " + error.getMessage());
                done.run();
            }

            @Override
            public void onAdDismissedFullScreenContent() {
                Log.i(TAG, "광고를 닫음");
            }
        });
        ad.show(activity);
    }

    /** 오늘은 더 필요 없으니 그만 받는다. 내일 앱을 열면 start가 다시 시작한다. */
    private static synchronized void stop() {
        InterstitialAdPreloader.destroy(AD_ID);
        started = false;
    }
}
