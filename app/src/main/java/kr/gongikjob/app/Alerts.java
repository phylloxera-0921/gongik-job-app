package kr.gongikjob.app;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 새 공고 알림: 설정을 기억하고, 몇 시간마다 공고 파일을 확인해서 새것이 있으면 알린다. */
final class Alerts {

    static final String EXTRA_SCOPE = "scope";

    private static final String TAG = "Alerts";
    private static final String HOST = "https://phylloxera-0921.github.io";
    private static final String CHANNEL = "new-jobs";
    private static final int JOB_ID = 1;
    private static final int KEEP = 3000; // 기억할 공고 번호의 수
    private static final long PERIOD = 3 * 60 * 60 * 1000L;

    private Alerts() {
    }

    private static SharedPreferences saved(Context context) {
        return context.getSharedPreferences("alerts", Context.MODE_PRIVATE);
    }

    private static JSONObject settings(Context context) throws JSONException {
        return new JSONObject(saved(context).getString("settings", "{}"));
    }

    static boolean allowed(Context context) {
        return context.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    /** 화면에서 고른 설정을 저장한다. 새로 켰거나 분야를 바꿨으면 지금 있는 공고는 이미 본 것으로 친다. */
    @SuppressLint("ApplySharedPref") // 앱이 바로 꺼져도 남게 끝까지 저장한다
    static void save(Context context, String text) {
        try {
            JSONObject before = settings(context);
            JSONObject now = new JSONObject(text);
            if (text.equals(saved(context).getString("settings", ""))) {
                return;
            }
            SharedPreferences.Editor editor = saved(context).edit().putString("settings", text);
            boolean on = now.getBoolean("on");
            if (!on || !before.optBoolean("on")) {
                editor.remove("known-central").remove("known-local");
            }
            editor.commit();
            schedule(context);
            if (on) {
                checkQuietly(context);
            }
        } catch (JSONException error) {
            Log.e(TAG, "알림 설정을 읽지 못함", error);
        }
    }

    /** 켜져 있으면 몇 시간마다 확인하게 예약하고, 꺼져 있으면 예약을 지운다. */
    static void schedule(Context context) throws JSONException {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (!settings(context).optBoolean("on")) {
            scheduler.cancel(JOB_ID);
        } else if (scheduler.getPendingJob(JOB_ID) == null) {
            scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, AlertJob.class))
                    .setPeriodic(PERIOD)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true) // 휴대폰을 껐다 켜도 계속
                    .build());
        }
    }

    /** 앱을 보고 있을 때는 알리지 않고, 지금 있는 공고를 본 것으로만 적어 둔다. */
    static void checkQuietly(Context context) {
        Context app = context.getApplicationContext();
        new Thread(() -> check(app, false)).start();
    }

    /** 공고를 확인한다. 인터넷 문제로 못 했으면 false. */
    static synchronized boolean check(Context context, boolean notify) {
        try {
            JSONObject settings = settings(context);
            if (!settings.optBoolean("on")) {
                return true;
            }
            // 밤에는 본 것으로 적지도 않아서, 아침에 확인할 때 알린다
            if (notify && (!allowed(context) || (settings.getBoolean("night") && isNight(LocalTime.now().getHour())))) {
                return true;
            }
            if (settings.getBoolean("central")) {
                checkScope(context, settings, false, notify);
            }
            if (settings.getBoolean("local")) {
                checkScope(context, settings, true, notify);
            }
            return true;
        } catch (IOException error) {
            Log.w(TAG, "공고 파일을 받지 못함", error);
            return false;
        } catch (JSONException error) {
            Log.e(TAG, "공고 파일을 읽지 못함", error);
            return true;
        }
    }

    static boolean isNight(int hour) {
        return hour >= 22 || hour < 8;
    }

    @SuppressLint("ApplySharedPref")
    private static void checkScope(Context context, JSONObject settings, boolean local, boolean notify)
            throws IOException, JSONException {
        String field = settings.getString("field");
        List<JSONObject> jobs = local
                ? NewJobs.ofField(download("/gongik-job/data/local-jobs.json"), null, field)
                : NewJobs.ofField(download(settings.getString("file")), download("/gongik-job/data/jobs-contract.json"), field);

        String key = local ? "known-local" : "known-central";
        JSONObject before = new JSONObject(saved(context).getString(key, "{}"));
        Set<String> known = new LinkedHashSet<>();
        JSONArray ids = before.optJSONArray("ids");
        for (int i = 0; ids != null && i < ids.length(); i++) {
            known.add(ids.getString(i));
        }

        // 처음이거나 분야가 바뀌었으면 비교할 것이 없으니 알리지 않는다
        boolean canCompare = ids != null && field.equals(before.optString("field"));
        if (!canCompare) {
            known.clear();
        }
        List<JSONObject> fresh = new ArrayList<>();
        for (JSONObject job : jobs) {
            String id = job.getString("id");
            if (!known.contains(id)) {
                fresh.add(job);
            }
            // 지금 있는 공고를 맨 뒤로 보내서, 오래된 번호부터 지워지게 한다
            known.remove(id);
            known.add(id);
        }
        if (notify && canCompare) {
            String today = LocalDate.now(ZoneId.of("Asia/Seoul")).toString();
            List<JSONObject> found = NewJobs.toShow(fresh, settings, local, today);
            if (!found.isEmpty()) {
                show(context, settings.getString("label"), found, local);
            }
        }
        // 목록에서 잠깐 빠졌다가 돌아온 공고를 또 알리지 않게, 옛 번호도 남겨 둔다
        List<String> keep = new ArrayList<>(known);
        JSONArray now = new JSONArray(keep.subList(Math.max(0, keep.size() - KEEP), keep.size()));
        saved(context).edit().putString(key, new JSONObject().put("field", field).put("ids", now).toString()).commit();
    }

    private static void show(Context context, String label, List<JSONObject> jobs, boolean local) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_DEFAULT));

        String title = context.getString(R.string.alert_title,
                context.getString(local ? R.string.local : R.string.central), label, jobs.size());
        Notification.InboxStyle lines = new Notification.InboxStyle();
        for (JSONObject job : jobs.subList(0, Math.min(jobs.size(), 5))) {
            lines.addLine(job.optString("organization") + ": " + job.optString("title"));
        }
        if (jobs.size() > 5) {
            lines.setSummaryText(context.getString(R.string.alert_more, jobs.size() - 5));
        }
        String first = jobs.get(0).optString("organization");
        String text = jobs.size() == 1
                ? first + ": " + jobs.get(0).optString("title")
                : context.getString(R.string.alert_others, first, jobs.size() - 1);

        int id = local ? 2 : 1;
        Intent open = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_SCOPE, local ? "local" : "central");
        manager.notify(id, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.icon_alert)
                .setColor(context.getColor(R.color.purple))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(lines)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, id, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build());
    }

    private static JSONArray download(String path) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(HOST + path).openConnection();
        try {
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setRequestProperty("Cache-Control", "no-cache");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException(path + ": " + connection.getResponseCode());
            }
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] part = new byte[8192];
                for (int size = input.read(part); size >= 0; size = input.read(part)) {
                    text.write(part, 0, size);
                }
            }
            return new JSONArray(text.toString("UTF-8"));
        } finally {
            connection.disconnect();
        }
    }
}
