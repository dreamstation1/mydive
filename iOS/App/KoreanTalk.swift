import Foundation

/// How a Korean speaker names apps and begins and ends a request.
enum KoreanTalk {
    /// Names for one app: what people say, and what may be under its icon.
    private static let apps: [[String]] = [
        ["유튜브", "youtube"], ["유튜브뮤직", "유튜브 뮤직", "youtube music"], ["인스타", "인스타그램", "instagram"],
        ["카톡", "카카오톡", "kakaotalk"], ["네이버", "naver"], ["네이버지도", "네이버 지도", "네이버맵", "naver map"],
        ["카카오맵", "kakaomap"], ["크롬", "chrome"], ["지메일", "gmail"], ["구글", "google"], ["구글맵", "구글 지도", "google maps"],
        ["넷플", "넷플릭스", "netflix"], ["틱톡", "tiktok"], ["디코", "디스코드", "discord"], ["스포티파이", "spotify"],
        ["페북", "페이스북", "facebook"], ["트위터", "엑스", "x"], ["스레드", "threads"], ["텔레그램", "telegram"],
        ["쿠팡", "coupang"], ["배민", "배달의민족"], ["당근", "당근마켓"], ["토스", "toss"], ["지피티", "챗지피티", "chatgpt"],
        ["클로드", "claude"], ["사파리", "safari"], ["설정", "settings"], ["앱스토어", "app store"],
    ]
    /// Everyday words too, so these count only together with "open".
    private static let words: [[String]] = [
        ["문자", "메시지", "messages"], ["카메라", "camera"], ["사진첩", "갤러리", "사진", "photos"], ["전화", "phone"], ["메모", "메모장", "notes"],
        ["시계", "clock"], ["캘린더", "달력", "calendar"], ["지도", "maps"], ["날씨", "weather"], ["계산기", "calculator"], ["음악", "music"],
    ]
    static var spoken: [String] { apps.flatMap { $0.filter(Hangul.korean) } }

    /// Other names to try when no app is called `name`.
    static func others(_ name: String) -> [String] {
        let name = name.lowercased()
        var bases = [name]
        for ending in ["으로", "을", "를", "에", "로"] where name.count > ending.count + 1 && name.hasSuffix(ending) { bases.append(String(name.dropLast(ending.count))) }
        var result = [String]()
        for other in bases.flatMap({ base in [base] + ((apps + words).first { $0.contains(base) } ?? []) }) where other != name && !result.contains(other) { result.append(other) }
        return result
    }

    /// The app a request begins with, as soon as that much was said:
    /// "유튜브 열어서 …", "인스타에서 …" or "카톡으로 …".
    static func opening(_ heard: String) -> String? {
        var parts = heard.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init)
        while let first = parts.first, ["야", "자", "음", "어", "그", "지금", "이제", "그럼"].contains(first) { parts.removeFirst() }
        guard parts.count > 1 else { return nil }
        for ending in ["에서", "으로", "로"] where parts[0].hasSuffix(ending) {
            let name = String(parts[0].dropLast(ending.count))
            if apps.contains(where: { $0.contains(name) }) { return name }
        }
        let name = parts.removeFirst()
        if parts.count > 1, ["앱", "어플", "좀"].contains(parts[0]) { parts.removeFirst() }
        let verbs = ["열어", "열고", "켜줘", "켜서", "켜고", "실행해", "들어가서", "들어가줘"]
        guard Hangul.korean(name) || Hangul.latin(name), !["홈", "이거", "그거", "저거", "문"].contains(name), verbs.contains(where: parts[0].hasPrefix) else { return nil }
        return name
    }

    /// Whether the words sound like a whole request, so a short pause is enough.
    static func complete(_ heard: String) -> Bool {
        guard let last = heard.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).last else { return false }
        return ["줘", "줘요", "세요", "해", "해라", "봐", "열어", "켜", "꺼", "보내", "올려", "내려", "눌러", "멈춰", "그만", "취소", "뒤로", "뭐야"].contains(where: last.hasSuffix)
    }
}
