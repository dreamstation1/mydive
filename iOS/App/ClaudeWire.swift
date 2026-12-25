import Foundation

/// The app keeps a call in one neutral shape. This turns it into a request for
/// Anthropic's own Messages API, and its stream back into steps.
enum ClaudeWire {
    static let messages = URL(string: "https://api.anthropic.com/v1/messages")!
    static let models = URL(string: "https://api.anthropic.com/v1/models?limit=1")!

    static func request(_ url: URL, key: String, timeout: TimeInterval) -> URLRequest {
        var request = URLRequest(url: url, timeoutInterval: timeout)
        request.setValue(key, forHTTPHeaderField: "x-api-key")
        request.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        return request
    }

    /// Dollars for a million tokens: read, written, read from the cache.
    /// Writing to the cache costs a quarter more than reading.
    static func price(_ model: String) -> (input: Double, output: Double, cached: Double) {
        if model.contains("haiku") { return (0.10, 0.50, 0.01) }
        if model.contains("opus") { return (4, 20, 0.20) }
        return (2, 10, 0.10)
    }
    static func dollars(_ model: String, _ usage: [String: Any]) -> Double {
        func count(_ key: String) -> Double { (usage[key] as? NSNumber)?.doubleValue ?? 0 }
        let price = price(model)
        return (count("input_tokens") * price.input + count("cache_creation_input_tokens") * price.input * 1.25
            + count("cache_read_input_tokens") * price.cached + count("output_tokens") * price.output) / 1_000_000
    }

    /// `messages` are what RouterCall keeps: user, assistant with `tool_calls`,
    /// and tool results. The last one holds the newest picture.
    static func body(model: String, system: String, tools: [[String: Any]], messages: [[String: Any]],
                     effort: String, maxTokens: Int = 2000, stream: Bool = true) -> [String: Any] {
        let mark: [String: Any] = ["type": "ephemeral"]
        // A step cut off halfway has no result, and Claude refuses one without the other.
        let answered = Set(messages.compactMap { $0["role"] as? String == "tool" ? $0["tool_call_id"] as? String : nil })
        var known = Set<String>()
        var turns = [(role: String, content: [[String: Any]])]()
        func add(_ role: String, _ blocks: [[String: Any]]) {
            guard !blocks.isEmpty else { return }
            if turns.last?.role == role { turns[turns.count - 1].content += blocks } else { turns.append((role, blocks)) }
        }
        for (index, message) in messages.enumerated() {
            // Everything before the newest picture is the same next time, so it is kept.
            if index == messages.count - 1, index > 0, !turns.isEmpty, var last = turns[turns.count - 1].content.last, last["type"] as? String != "thinking" {
                last["cache_control"] = mark
                turns[turns.count - 1].content[turns[turns.count - 1].content.count - 1] = last
            }
            switch message["role"] as? String {
            case "assistant":
                var blocks = [[String: Any]]()
                let calls = (message["tool_calls"] as? [[String: Any]] ?? []).filter { answered.contains($0["id"] as? String ?? "") }
                if !calls.isEmpty { blocks += message["thoughts"] as? [[String: Any]] ?? [] }
                let words = (message["content"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                if !words.isEmpty { blocks.append(["type": "text", "text": words]) }
                for call in calls {
                    let id = call["id"] as? String ?? "", function = call["function"] as? [String: Any]
                    let input = (try? JSONSerialization.jsonObject(with: Data((function?["arguments"] as? String ?? "{}").utf8))) as? [String: Any] ?? [:]
                    known.insert(id)
                    blocks.append(["type": "tool_use", "id": id, "name": function?["name"] as? String ?? "", "input": input])
                }
                add("assistant", blocks)
            case "tool":
                guard let id = message["tool_call_id"] as? String, known.contains(id) else { continue }
                add("user", [["type": "tool_result", "tool_use_id": id, "content": message["content"] as? String ?? ""]])
            default:
                if let words = message["content"] as? String {
                    if !words.isEmpty { add("user", [["type": "text", "text": words]]) }
                } else {
                    add("user", (message["content"] as? [[String: Any]] ?? []).compactMap(part))
                }
            }
        }
        if turns.first?.role == "assistant" { turns.insert(("user", [["type": "text", "text": "(The call goes on.)"]]), at: 0) }
        var body: [String: Any] = [
            "model": model, "max_tokens": maxTokens, "stream": stream,
            // Tools come before the instructions, so one mark keeps both.
            "system": [["type": "text", "text": system, "cache_control": mark] as [String: Any]],
            "tools": tools.map { ["name": $0["name"] ?? "", "description": $0["description"] ?? "", "input_schema": $0["parameters"] ?? [:]] },
            "messages": turns.map { ["role": $0.role, "content": $0.content] as [String: Any] },
        ]
        if model.contains("haiku") { body["thinking"] = ["type": "disabled"] } else { body["output_config"] = ["effort": effort] }
        return body
    }
    private static func part(_ part: [String: Any]) -> [String: Any]? {
        if part["type"] as? String == "text" { return ["type": "text", "text": part["text"] as? String ?? ""] }
        guard let url = (part["image_url"] as? [String: Any])?["url"] as? String, let comma = url.firstIndex(of: ",") else { return nil }
        return ["type": "image", "source": ["type": "base64", "media_type": "image/jpeg", "data": String(url[url.index(after: comma)...])]]
    }

    /// Reads one stream, event by event.
    struct Reader {
        struct Call { let index: Int; var id: String?; var name: String?; var arguments: String? }
        private(set) var usage = [String: Any]()
        /// Claude wants its thoughts back beside the results of its steps.
        private(set) var thoughts = [[String: Any]]()
        private var steps = [Int: Int](), thinking = [Int: [String: Any]]()

        mutating func read(_ event: [String: Any]) throws -> (text: String?, calls: [Call]) {
            let at = event["index"] as? Int ?? 0
            switch event["type"] as? String {
            case "error":
                throw Failure(kind: (event["error"] as? [String: Any])?["type"] as? String ?? "")
            case "message_start":
                note((event["message"] as? [String: Any])?["usage"])
            case "message_delta":
                note(event["usage"])
            case "content_block_start":
                let block = event["content_block"] as? [String: Any] ?? [:]
                switch block["type"] as? String {
                case "tool_use":
                    let index = steps.count
                    steps[at] = index
                    return (nil, [Call(index: index, id: block["id"] as? String, name: block["name"] as? String)])
                case "thinking", "redacted_thinking": thinking[at] = block
                case "text": return (block["text"] as? String, [])
                default: break
                }
            case "content_block_delta":
                let delta = event["delta"] as? [String: Any] ?? [:]
                switch delta["type"] as? String {
                case "text_delta": return (delta["text"] as? String, [])
                case "input_json_delta":
                    if let index = steps[at] { return (nil, [Call(index: index, arguments: delta["partial_json"] as? String)]) }
                case "thinking_delta":
                    let grown = (thinking[at]?["thinking"] as? String ?? "") + (delta["thinking"] as? String ?? "")
                    thinking[at]?["thinking"] = grown
                case "signature_delta":
                    let signature = (thinking[at]?["signature"] as? String ?? "") + (delta["signature"] as? String ?? "")
                    self.thinking[at]?["signature"] = signature
                default: break
                }
            case "content_block_stop":
                if let done = thinking.removeValue(forKey: at) { thoughts.append(done) }
            default: break
            }
            return (nil, [])
        }
        private mutating func note(_ more: Any?) { usage.merge(more as? [String: Any] ?? [:]) { $1 } }
    }
    struct Failure: Error {
        let kind: String
        var status: Int {
            ["invalid_request_error": 400, "authentication_error": 401, "billing_error": 402, "permission_error": 403,
             "not_found_error": 404, "rate_limit_error": 429, "overloaded_error": 529][kind] ?? 500
        }
    }
}
