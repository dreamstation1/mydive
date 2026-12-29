package app.mydive;

import java.util.List;
import java.util.Locale;

/** What to make of words that were heard while Claude works or speaks. */
final class Talk {
    private static final List<String> STOP = List.of("멈춰", "멈춰줘", "그만", "그만해", "그만해줘", "스톱", "정지", "취소", "취소해", "잠깐", "잠깐만", "하지마", "조용히해", "됐어", "stop");
    private static final List<String> CALL = List.of("야", "아니", "말고", "클로드", "다이브", "그거말고", "잠깐");
    private static final List<String> REQUEST = List.of("줘", "줘요", "줄래", "세요", "해", "해라", "봐", "열어", "켜", "꺼", "보내", "올려", "내려", "눌러", "말고", "뒤로", "뭐야", "어때", "알려");

    static String flat(String words) { return words.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }

    static boolean stop(String words) {
        String flat = flat(words);
        for (String call : List.of("야", "클로드", "아니")) while (flat.startsWith(call) && flat.length() > call.length()) flat = flat.substring(call.length());
        return STOP.contains(flat);
    }
    /** Whether words said during a job are meant for Claude, and not for someone else in the room. */
    static boolean breaksIn(String words) {
        String flat = flat(words);
        return CALL.stream().anyMatch(flat::startsWith) || flat.length() > 2 && REQUEST.stream().anyMatch(flat::endsWith);
    }
    /** The microphone also hears Claude's voice. What is left of `heard` that Claude didn't just say, or "". */
    static String without(String heard, String spoken) {
        String said = flat(spoken);
        if (said.isEmpty()) return heard;
        String[] parts = heard.trim().split("\\s+");
        int from = 0;
        while (from < parts.length && share(flat(parts[from]), said) >= 0.5) from++;
        String rest = String.join(" ", List.of(parts).subList(from, parts.length));
        if (stop(rest)) return rest;
        String flat = flat(rest);
        // A few odd syllables are more likely Claude's own voice, misheard.
        return flat.length() < 4 || share(flat, said) >= 0.4 ? "" : rest;
    }
    /** How much of `part` is found in `whole`, by pairs of letters. */
    private static double share(String part, String whole) {
        if (part.length() < 2) return part.isEmpty() || whole.contains(part) ? 1 : 0;
        int found = 0;
        for (int i = 0; i + 2 <= part.length(); i++) if (whole.contains(part.substring(i, i + 2))) found++;
        return found / (double) (part.length() - 1);
    }
}
