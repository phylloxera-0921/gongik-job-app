package kr.gongikjob.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** 안드로이드가 몇 시간마다 깨워 주면 새 공고를 확인한다. */
public class AlertJob extends JobService {

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            boolean done = Alerts.check(getApplicationContext(), true);
            jobFinished(params, !done); // 인터넷 문제로 못 했으면 조금 뒤에 다시
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
