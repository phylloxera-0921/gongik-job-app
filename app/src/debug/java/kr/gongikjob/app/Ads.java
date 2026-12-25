package kr.gongikjob.app;

import android.app.Activity;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import com.google.android.libraries.ads.mobile.sdk.MobileAds;
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize;
import com.google.android.libraries.ads.mobile.sdk.banner.AdView;
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd;
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest;
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback;
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError;
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig;

/** 화면 맨 위의 배너 광고. 시험용 앱에만 들어간다. */
final class Ads {

    static final boolean INCLUDED = true;

    private static final String TAG = "Ads";
    // 구글이 공개한 시험용 번호. 진짜 번호로 시험하면 계정이 정지될 수 있으니 시험용 앱에서는 바꾸지 않는다
    private static final String APP_ID = "ca-app-pub-3940256099942544~3347511713";
    private static final String AD_ID = "ca-app-pub-3940256099942544/9214589741";

    private static final int GAP = 10; // 배너와 앱의 버튼 사이. 잘못 누르지 않게 띄운다

    private static boolean initialized; // 화면을 다시 만들어도 광고 도구는 한 번만 켠다

    private final Activity activity;
    private final FrameLayout space;
    private final int height;
    private AdView banner; // 광고 도구가 켜진 다음에 생긴다
    private boolean closed;

    Ads(Activity activity) {
        this.activity = activity;
        // 광고가 늦게 와도 공고가 밀리지 않게, 자리를 처음부터 비워 둔다
        space = new FrameLayout(activity);
        float dp = activity.getResources().getDisplayMetrics().density;
        height = Math.round((AdSize.BANNER_HEIGHT + GAP) * dp);
        space.setMinimumHeight(height);

        // 광고 도구를 켜는 일은 오래 걸려서 화면을 멈추지 않게 따로 한다
        new Thread(() -> {
            synchronized (Ads.class) {
                if (!initialized) {
                    MobileAds.initialize(activity.getApplicationContext(),
                            new InitializationConfig.Builder(APP_ID).build());
                    initialized = true;
                }
            }
            activity.runOnUiThread(this::load);
        }).start();
    }

    /** 화면 맨 위에 넣을 자리. */
    View view() {
        return space;
    }

    /** 자리의 높이. index.html의 .banner-moves도 같은 높이(60px)를 비운다. */
    int height() {
        return height;
    }

    /** 배너를 한 번 부탁한다. 인터넷이 끊겨서 못 받으면 광고 도구가 알아서 다시 받는다. */
    private void load() {
        if (closed) {
            return;
        }
        banner = new AdView(activity);
        space.addView(banner, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        banner.loadAd(new BannerAdRequest.Builder(AD_ID, AdSize.BANNER).build(), new AdLoadCallback<BannerAd>() {
            @Override
            public void onAdLoaded(BannerAd ad) {
                Log.i(TAG, "배너를 받음");
            }

            @Override
            public void onAdFailedToLoad(LoadAdError error) {
                Log.w(TAG, "배너를 받지 못함: " + error.getMessage());
            }
        });
    }

    void close() {
        closed = true;
        if (banner != null) {
            space.removeView(banner);
            banner.destroy();
        }
    }
}
