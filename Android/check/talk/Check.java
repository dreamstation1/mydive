package app.mydive;

/** Runs on the computer that builds the app. */
public final class Check {
    static int bad;
    static void is(Object got, Object want, String what) { if (!got.equals(want)) { bad++; System.out.println("FAIL " + what + ": " + got); } }
    public static void main(String[] none) {
        String reply = "유튜브에서 고양이 영상 찾았어. 첫 번째 영상을 틀어 놨어.";
        is(Talk.without("유튜브에서 고양이 영상 찾았어", reply), "", "own voice");
        is(Talk.without("유튜브에서 고양이 영상 차자써 첫 번째", reply), "", "own voice, misheard");
        is(Talk.without("고양이 영상 찾았어 멈춰", reply), "멈춰", "stop after own voice");
        is(Talk.without("그만", reply), "그만", "stop alone");
        is(Talk.without("유튜브에서 고양이 아니 강아지로 틀어줘", reply), "아니 강아지로 틀어줘", "a request over the voice");
        is(Talk.without("카톡 열어줘", reply), "카톡 열어줘", "another request");
        is(Talk.without("카톡 열어줘", ""), "카톡 열어줘", "nothing was said");
        for (String s : new String[]{"멈춰", "야 멈춰", "그만해!", "아니 그만", "클로드 잠깐만"}) is(Talk.stop(s), true, s);
        for (String s : new String[]{"그만두는 방법 검색해줘", "야", "아니", "멈춰 있는 영상 틀어줘"}) is(Talk.stop(s), false, s);
        for (String s : new String[]{"아니 네이버 말고 구글", "카톡 열어줘", "볼륨 좀 내려", "야 그거 아니야"}) is(Talk.breaksIn(s), true, s);
        for (String s : new String[]{"오늘 밥 맛있었다", "응", "해", "엄마가 그랬는데"}) is(Talk.breaksIn(s), false, s);
        System.out.println(bad == 0 ? "talk ok" : "talk failed"); System.exit(bad);
    }
}
