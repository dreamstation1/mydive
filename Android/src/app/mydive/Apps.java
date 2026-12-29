package app.mydive;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Finds an installed app by the name a Korean speaker uses. */
final class Apps {
    private static final String[][] NAMES = {
        {"유튜브", "youtube"}, {"유튜브뮤직", "유튜브음악", "youtubemusic", "ytmusic"}, {"인스타", "인스타그램", "instagram"},
        {"카톡", "카카오톡", "kakaotalk"}, {"네이버", "naver"}, {"네이버지도", "네이버맵", "navermap"}, {"카카오맵", "kakaomap"},
        {"크롬", "chrome"}, {"지메일", "gmail"}, {"구글", "google"}, {"구글맵", "구글지도", "지도", "maps", "googlemaps"},
        {"넷플", "넷플릭스", "netflix"}, {"틱톡", "tiktok"}, {"디코", "디스코드", "discord"}, {"스포티파이", "spotify"},
        {"페북", "페이스북", "facebook"}, {"트위터", "엑스", "x"}, {"스레드", "threads"}, {"텔레그램", "telegram"}, {"쿠팡", "coupang"},
        {"배민", "배달의민족"}, {"당근", "당근마켓"}, {"토스", "toss"}, {"지피티", "챗지피티", "chatgpt"}, {"클로드", "claude"},
        {"설정", "settings"}, {"플레이스토어", "구글플레이", "playstore", "googleplaystore"}, {"웨일", "네이버웨일", "whale"},
        {"문자", "메시지", "messages"}, {"카메라", "camera"}, {"갤러리", "사진첩", "사진", "gallery", "photos", "포토"}, {"전화", "phone"},
        {"메모", "메모장", "samsungnotes", "삼성노트", "노트", "notes", "keep"}, {"시계", "알람", "clock"}, {"캘린더", "달력", "calendar"},
        {"계산기", "calculator"}, {"인터넷", "삼성인터넷", "samsunginternet", "internet"}, {"파일", "내파일", "files", "myfiles"},
    };
    private static String flat(CharSequence name) { return name.toString().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }

    static String open(Context context, String asked) throws Trouble {
        PackageManager packages = context.getPackageManager();
        List<ResolveInfo> all = packages.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        String wanted = flat(asked);
        List<String> names = new ArrayList<>(List.of(wanted));
        for (String[] group : NAMES) if (List.of(group).contains(wanted)) names.addAll(List.of(group));
        ResolveInfo found = null;
        for (String name : names) if (found == null && !name.isEmpty()) for (ResolveInfo app : all) if (flat(app.loadLabel(packages)).equals(name)) { found = app; break; }
        if (found == null && wanted.length() > 1) for (ResolveInfo app : all) if (flat(app.loadLabel(packages)).contains(wanted)) { found = app; break; }
        if (found == null) {
            StringBuilder have = new StringBuilder();
            for (ResolveInfo app : all) have.append(have.length() > 0 ? ", " : "").append(app.loadLabel(packages));
            throw new Trouble("No app has that name. Installed: " + (have.length() > 2500 ? have.substring(0, 2500) : have));
        }
        context.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(found.activityInfo.packageName, found.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        return "Opened " + found.loadLabel(packages) + ".";
    }
}
