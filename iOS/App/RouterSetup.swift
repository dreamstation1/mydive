import Foundation

/// A model that looks at the screen and picks the steps.
struct RouterModel: Codable, Identifiable, Hashable, Sendable {
    let id: String
    var name: String
    var maker: String
    /// Claude and GPT count in pixels of the picture, others in thousandths.
    var pixels: Bool
    /// GPT sends one step at a time, so its tap can carry the next ones along.
    var chains: Bool?
    /// Claude's `reasoning` setting as JSON. Thinking first costs time on every step.
    var reasoning: String?
    /// More request settings as JSON, such as a faster service tier.
    var extra: String?
    /// Our own test, if it took part: seconds to choose a step, requests done
    /// right out of `trials`, and what ten requests cost in US cents.
    var pace: Double?
    var passed: Int?
    var cents: Double?

    /// One the owner named that isn't in Claude's list.
    static func named(_ id: String) -> Self {
        let parts = id.split(separator: "/", maxSplits: 1).map(String.init)
        return Self(id: id, name: parts.last ?? id, maker: parts.count > 1 ? parts[0].capitalized : "Claude",
                    pixels: counted(id), chains: id.hasPrefix("openai/") ? true : nil)
    }
    static func counted(_ id: String) -> Bool { true }
}

/// The owner's own request settings, on top of whichever model is chosen.
/// Nil keeps ours.
struct RouterTuning: Codable, Equatable, Sendable {
    enum Thinking: String, Codable, CaseIterable, Identifiable, Sendable {
        case off, minimal, low, medium, high
        var id: String { rawValue }
    }
    var thinking: Thinking?
    /// The longest side of the picture. Bigger is easier to read and slower.
    var side: Int?
    /// Whether taps count in pixels of the picture or in thousandths of it.
    var pixels: Bool?
    var temperature: Double?
    /// Added to the instructions, and JSON added to every request.
    var words: String?
    var json: String?

    /// The phone's keyboard likes to write curly quotes.
    static func object(_ json: String?) -> [String: Any]? {
        guard let json else { return nil }
        let plain = json.replacingOccurrences(of: "[\u{201C}\u{201D}]", with: "\"", options: .regularExpression)
        return try? JSONSerialization.jsonObject(with: Data(plain.utf8)) as? [String: Any]
    }
    var changes: Int {
        [thinking != nil, side != nil, pixels != nil, temperature != nil, words?.isEmpty == false, Self.object(json)?.isEmpty == false].count { $0 }
    }
}

/// What listens, what acts and how eager both are.
struct RouterSetup: Codable, Equatable, Sendable {
    var hands: RouterModel
    /// Think as soon as the owner seems to have finished, and open a named app
    /// while they are still talking.
    var eager = true
    /// Do "Open Maps" or "Go home" without a model.
    var instant = true
    /// Optional, so a setup saved by an earlier build still opens.
    private var tuned: RouterTuning?
    var tuning: RouterTuning {
        get { tuned ?? RouterTuning() }
        set { tuned = newValue == RouterTuning() ? nil : newValue }
    }
    init(hands: RouterModel) { self.hands = hands }
    /// How many of the settings under Advanced its owner has changed.
    var changes: Int { tuning.changes + (eager ? 0 : 1) + (instant ? 0 : 1) }

    private static let slot = "router-setup"
    @MainActor private static var kept: Self?
    @MainActor static var saved: Self {
        get {
            if let kept { return kept }
            let read = UserDefaults.standard.data(forKey: slot).flatMap { try? JSONDecoder().decode(Self.self, from: $0) }.map { setup in
                // Tested models keep the settings this version of the app ships.
                var setup = setup
                if let known = RouterModel.tested.first(where: { $0.id == setup.hands.id }) { setup.hands = known }
                return setup
            } ?? Self(hands: Preset.balanced.model)
            kept = read
            return read
        }
        set {
            kept = newValue
            UserDefaults.standard.set(try? JSONEncoder().encode(newValue), forKey: slot)
        }
    }

    /// Three places between fast and careful.
    enum Preset: Int, CaseIterable, Identifiable, Sendable {
        case fastest, balanced, careful
        var id: Int { rawValue }
    }
    var preset: Preset? { Preset.allCases.first { $0.model.id == hands.id } }
}

/// The last call, in numbers only. Shown to its owner, kept on this phone.
struct RouterTally: Codable, Equatable, Sendable {
    var model: String
    var ended = Date()
    var requests = 0, steps = 0
    /// From the end of the owner's voice to the first step, and from step to step.
    var first: Double?
    var each: Double?
    var dollars = 0.0

    private static let slot = "router-tally"
    static var last: Self? {
        get { UserDefaults.standard.data(forKey: slot).flatMap { try? JSONDecoder().decode(Self.self, from: $0) } }
        set { UserDefaults.standard.set(newValue.flatMap { try? JSONEncoder().encode($0) }, forKey: slot) }
    }
    static func middle(_ values: [Double]) -> Double? {
        values.isEmpty ? nil : values.sorted()[values.count / 2]
    }
}

/// Whether a key works. Asking costs nothing.
enum RouterCatalog {
    static func accepts(_ key: String) async throws -> Bool {
        let (_, response) = try await URLSession(configuration: .ephemeral).data(for: ClaudeWire.request(ClaudeWire.models, key: key, timeout: 10))
        return (response as? HTTPURLResponse)?.statusCode == 200
    }
}
