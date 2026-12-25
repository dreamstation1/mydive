import Foundation

/// Korean on the standard two-set keyboard. iOS puts the letters together
/// itself, so a syllable is just the keys a person would press.
enum Hangul {
    private static let first = ["r", "R", "s", "e", "E", "f", "a", "q", "Q", "t", "T", "d", "w", "W", "c", "z", "x", "v", "g"]
    private static let middle = ["k", "o", "i", "O", "j", "p", "u", "P", "h", "hk", "ho", "hl", "y", "n", "nj", "np", "nl", "b", "m", "ml", "l"]
    private static let last = ["", "r", "R", "rt", "s", "sw", "sg", "e", "f", "fr", "fa", "fq", "ft", "fx", "fv", "fg", "a", "q", "qt", "t", "T", "d", "w", "c", "z", "x", "v", "g"]
    private static let single = ["r", "R", "rt", "s", "sw", "sg", "e", "E", "f", "fr", "fa", "fq", "ft", "fx", "fv", "fg", "a", "q", "Q", "qt", "t", "T", "d", "w", "W", "c", "z", "x", "v", "g"]

    /// The Latin letters on the same keys, or nil when it isn't Korean.
    static func keys(_ scalar: Unicode.Scalar) -> String? {
        let value = Int(scalar.value)
        switch value {
        case 0xAC00...0xD7A3:
            let at = value - 0xAC00
            return first[at / 588] + middle[at % 588 / 28] + last[at % 28]
        case 0x3131...0x314E: return single[value - 0x3131]
        case 0x314F...0x3163: return middle[value - 0x314F]
        default: return nil
        }
    }
    static func korean(_ text: String) -> Bool { text.unicodeScalars.contains { keys($0) != nil } }
    static func latin(_ text: String) -> Bool { text.unicodeScalars.contains { $0.isASCII && $0.properties.isAlphabetic } }
}
