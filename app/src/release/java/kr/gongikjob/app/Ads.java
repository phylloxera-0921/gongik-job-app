package kr.gongikjob.app;

import android.app.Activity;
import android.content.Context;

/** 스토어용 앱에는 광고가 없다. 광고가 있는 것은 src/debug의 Ads.java. */
final class Ads {

    static final boolean INCLUDED = false;

    private Ads() {
    }

    static void start(Context context) {
    }

    static boolean ready(Context context) {
        return false;
    }

    static void show(Activity activity, Runnable done) {
        done.run();
    }
}
