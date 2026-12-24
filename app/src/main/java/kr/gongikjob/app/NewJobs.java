package kr.gongikjob.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 어떤 공고를 알릴지 고른다. 규칙은 index.html의 목록과 같아야 한다. */
final class NewJobs {

    private static final Set<String> CONTRACTS =
            new HashSet<>(Arrays.asList("비정규직", "기간제", "일반계약직", "전문계약직"));

    private NewJobs() {
    }

    /** 고른 분야의 모든 공고. 지역이나 "계약직 포함"을 나중에 바꿔도 옛 공고가 새것으로 보이지 않게 여기서는 거르지 않는다. */
    static List<JSONObject> ofField(JSONArray jobs, JSONArray contracts, String field) throws JSONException {
        List<JSONObject> found = new ArrayList<>();
        for (int i = 0; i < jobs.length(); i++) {
            JSONObject job = jobs.getJSONObject(i);
            // 중앙 파일(contracts가 있음)은 이미 분야별로 나뉘어 있다
            if (contracts != null || "yes".equals(localMatch(job, field))) {
                found.add(job);
            }
        }
        for (int i = 0; contracts != null && i < contracts.length(); i++) {
            JSONObject job = contracts.getJSONObject(i);
            if (contains(job.getJSONArray("fields"), field)) {
                found.add(job);
            }
        }
        return found;
    }

    /** 그중에서 알릴 공고: 접수 중이고, 고른 지역과 "계약직 포함"에 맞는 것. 내용이 똑같은 공고는 하나만. */
    static List<JSONObject> toShow(List<JSONObject> jobs, JSONObject settings, boolean local, String today)
            throws JSONException {
        boolean withContracts = settings.getJSONObject("contract").getBoolean(local ? "local" : "central");
        List<JSONObject> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JSONObject job : jobs) {
            String deadline = job.optString("deadline");
            if (!job.isNull("deadline") && !deadline.isEmpty() && deadline.compareTo(today) < 0) {
                continue;
            }
            if ((!withContracts && isContract(job)) || isGraduateOnly(job)) {
                continue;
            }
            if (local) {
                String same = job.optString("organization") + "\n" + job.optString("title") + "\n"
                        + job.optString("startDate") + "\n" + deadline + "\n" + job.optString("hireTypes");
                if (!inRegion(job, settings) || !seen.add(same)) {
                    continue;
                }
            }
            found.add(job);
        }
        return found;
    }

    private static String localMatch(JSONObject job, String field) {
        if ("기계".equals(field)) {
            return job.optString("mechanical");
        }
        JSONObject fields = job.optJSONObject("fields");
        return fields == null ? "no" : fields.optString(field, "no");
    }

    private static boolean isContract(JSONObject job) throws JSONException {
        JSONArray types = job.getJSONArray("hireTypes");
        for (int i = 0; i < types.length(); i++) {
            if (!CONTRACTS.contains(types.getString(i))) {
                return false;
            }
        }
        return true;
    }

    /** 석사나 박사만 지원할 수 있는 공고. 화면에서도 "석·박사 포함"을 눌러야 보인다. */
    private static boolean isGraduateOnly(JSONObject job) throws JSONException {
        JSONArray names = job.optJSONArray("education");
        for (int i = 0; names != null && i < names.length(); i++) {
            if (!names.getString(i).contains("석사") && !names.getString(i).contains("박사")) {
                return false;
            }
        }
        return names != null && names.length() > 0;
    }

    private static boolean inRegion(JSONObject job, JSONObject settings) throws JSONException {
        String region = job.optString("region");
        JSONArray regions = settings.optJSONArray("regions");
        JSONArray otherThan = settings.optJSONArray("otherThan");
        return (regions == null || contains(regions, region)) && (otherThan == null || !contains(otherThan, region));
    }

    private static boolean contains(JSONArray names, String name) throws JSONException {
        for (int i = 0; i < names.length(); i++) {
            if (name.equals(names.getString(i))) {
                return true;
            }
        }
        return false;
    }
}
