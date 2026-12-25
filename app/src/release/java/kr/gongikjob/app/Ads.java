package kr.gongikjob.app;

import android.app.Activity;
import android.view.View;

/** 스토어용 앱에는 광고가 없다. 광고가 있는 것은 src/debug의 Ads.java. */
final class Ads {

    static final boolean INCLUDED = false;

    Ads(Activity activity) {
    }

    View view() {
        return null;
    }

    int height() {
        return 0;
    }

    void close() {
    }
}
