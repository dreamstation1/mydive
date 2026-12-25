import Foundation
import UIKit

extension RouterSetup {
    /// The chosen model, counting the way its owner said.
    var fitted: RouterModel {
        var hands = hands
        hands.pixels = tuning.pixels ?? hands.pixels
        return hands
    }
    /// A whole request, the same for a call and for the test below.
    func body(_ messages: [[String: Any]], hands: RouterModel, folds: Bool) -> [String: Any] {
        let more = tuning.words?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let thinking = tuning.thinking ?? .low
        return ClaudeWire.body(model: hands.id,
                               system: PhoneMove.manual(pixels: hands.pixels, folds: folds) + (more.isEmpty ? "" : "\nThe owner added: " + more),
                               tools: PhoneMove.tools(pixels: hands.pixels, chains: hands.chains == true), messages: messages,
                               effort: [.off, .minimal].contains(thinking) ? "low" : thinking.rawValue,
                               maxTokens: [.medium, .high].contains(thinking) ? 8000 : 2000)
    }
}

/// One tap on a drawn keypad, asked for the way a call does. It shows whether a
/// model sees, uses tools and counts as expected before a call depends on it.
enum RouterProbe {
    enum Outcome: Equatable {
        case hit(seconds: Double)
        /// Right, once its numbers are read the other way.
        case turned(pixels: Bool)
        case missed
        case failed(String)
    }
    private static let target = (column: 2, row: 1), columns = 3, rows = 4

    static func run(_ setup: RouterSetup) async -> Outcome {
        guard let key = RouterVault.read() else { return .failed("Connect Claude first.") }
        guard let image = keypad().cgImage, let photo = ScreenPatch.photo(image, tall: setup.tuning.side ?? 1024) else { return .missed }
        let hands = setup.fitted, size = (Double(photo.width), Double(photo.height))
        var body = setup.body([["role": "user", "content": [
            ["type": "text", "text": "Tap the 6." + (hands.pixels ? " The screen now, \(photo.width) by \(photo.height) pixels:" : " The screen now:")],
            ["type": "image_url", "image_url": ["url": "data:image/jpeg;base64," + photo.data.base64EncodedString()]],
        ] as [[String: Any]]]], hands: hands, folds: false)
        body["stream"] = false
        var request = ClaudeWire.request(ClaudeWire.messages, key: key, timeout: 30)
        request.httpMethod = "POST"
        request.httpBody = try? JSONSerialization.data(withJSONObject: body)
        let http = URLSession(configuration: .ephemeral)
        // So the time is the model's and not the first connection's.
        _ = try? await RouterCatalog.accepts(key)
        let start = ContinuousClock.now
        guard let (data, response) = try? await http.data(for: request) else { return .failed("No answer in time.") }
        let spent = (ContinuousClock.now - start) / .seconds(1)
        let answer = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard status == 200, answer?["error"] == nil else {
            // Claude names the setting that didn't fit.
            if let words = (answer?["error"] as? [String: Any])?["message"] as? String, !words.isEmpty { return .failed("Claude says: " + words.prefix(200)) }
            return .failed(RouterCall.Refusal(status: status == 200 ? 500 : status).fault.message)
        }
        guard let call = (answer?["content"] as? [[String: Any]])?.first(where: { $0["type"] as? String == "tool_use" }),
              let name = call["name"] as? String, let input = call["input"] as? [String: Any],
              let packed = try? JSONSerialization.data(withJSONObject: input) else { return .missed }
        let arguments = String(decoding: packed, as: UTF8.self)
        func right(_ pixels: Bool) -> Bool {
            guard case .tap(let x, let y) = PhoneMove.read(name, arguments, size: pixels ? size : (1000, 1000)) else { return false }
            return spot(target.column, target.row).contains(CGPoint(x: x, y: y))
        }
        return right(hands.pixels) ? .hit(seconds: spent) : right(!hands.pixels) ? .turned(pixels: !hands.pixels) : .missed
    }

    /// Where a key is, as fractions of the screen. The six is off center, so
    /// pixels and thousandths land in different places.
    private static func spot(_ column: Int, _ row: Int) -> CGRect {
        CGRect(x: 0.08 + 0.3 * Double(column), y: 0.4 + 0.12 * Double(row), width: 0.24, height: 0.1)
    }
    private static func keypad() -> UIImage {
        let size = CGSize(width: 603, height: 1311), format = UIGraphicsImageRendererFormat()
        format.scale = 2
        return UIGraphicsImageRenderer(size: size, format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: size))
            for row in 0..<rows {
                for column in 0..<columns {
                    let part = spot(column, row)
                    let box = CGRect(x: part.minX * size.width, y: part.minY * size.height, width: part.width * size.width, height: part.height * size.height)
                    UIColor(white: 0.9, alpha: 1).setFill()
                    UIBezierPath(roundedRect: box, cornerRadius: 28).fill()
                    let sign = NSAttributedString(string: ["1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"][row * columns + column],
                                                  attributes: [.font: UIFont.systemFont(ofSize: 58), .foregroundColor: UIColor.black])
                    let bounds = sign.size()
                    sign.draw(at: CGPoint(x: box.midX - bounds.width / 2, y: box.midY - bounds.height / 2))
                }
            }
        }
    }
}
