import Foundation

/// Measured on December 22, 2026: two rounds of seven requests in Apple's own
/// apps on an iPhone 18 Pro simulator, through the app's own code. Right means
/// the phone showed the result and the answer came within 50 seconds. `pace` is
/// the median until a whole step arrives, from a separate test of 21 taps.
/// Terra did its requests on the standard tier, which is slower, and ran out of
/// time twice. More in Docs/Checks.md.
extension RouterModel {
    static let tested = [
        RouterModel(id: "claude-sonnet-5-6", name: "Claude Sonnet 5.6", maker: "Anthropic", pixels: true,
                    reasoning: #"{"effort":"low"}"#, pace: 1.3, passed: 14, cents: 69),
        RouterModel(id: "claude-opus-5-6", name: "Claude Opus 5.6", maker: "Anthropic", pixels: true,
                    reasoning: #"{"effort":"low"}"#, pace: 1.8, passed: 14, cents: 123),
        RouterModel(id: "claude-haiku-5-5", name: "Claude Haiku 5.5", maker: "Anthropic", pixels: true,
                    reasoning: #"{"enabled":false}"#, pace: 1.1, passed: 11, cents: 6),
    ]
    static let trials = 14
}
extension RouterSetup.Preset {
    var model: RouterModel {
        switch self {
        case .fastest: RouterModel.tested[2]
        case .balanced: RouterModel.tested[0]
        case .careful: RouterModel.tested[1]
        }
    }
}
