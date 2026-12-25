import Foundation
func check(_ ok: Bool, _ what: String) { if !ok { print("FAILED:", what); exit(1) }; print("ok:", what) }
func keys(_ t: String) -> String { t.unicodeScalars.map { Hangul.keys($0) ?? String($0) }.joined() }
check(keys("안녕") == "dkssud", "안녕"); check(keys("10분 늦어") == "10qns smwdj", "10분 늦어")
check(keys("괜찮아 떡볶이 의왕") == "rhoscksgdk EjrqhRdl dmldhkd", "겹받침과 된소리"); check(Hangul.keys("a") == nil, "English is not Korean")
check(Hangul.korean("ㅋㅋ") && Hangul.latin("ok요") && !Hangul.latin("안녕 1!"), "scripts")

check(KoreanTalk.opening("유튜브 열어서 고양이") == "유튜브" && KoreanTalk.opening("인스타에서 엄마한테") == "인스타" && KoreanTalk.opening("카톡으로 늦는다고") == "카톡", "app named first")
check(KoreanTalk.opening("홈으로 가줘") == nil && KoreanTalk.opening("바로 보내줘") == nil && KoreanTalk.opening("유튜브 열지 마") == nil && KoreanTalk.opening("사진에서 이거") == nil, "no app named")
check(KoreanTalk.others("카톡").contains("카카오톡") && KoreanTalk.others("유튜브를").contains("youtube"), "other names")
check(KoreanTalk.complete("엄마한테 늦는다고 보내줘") && !KoreanTalk.complete("엄마한테"), "whole request")

let call: (String, String) -> [String: Any] = { id, name in ["id": id, "type": "function", "function": ["name": name, "arguments": "{\"x\":1}"]] }
let picture: [String: Any] = ["role": "user", "content": [["type": "text", "text": "now"], ["type": "image_url", "image_url": ["url": "data:image/jpeg;base64,QUJD"]]] as [[String: Any]]]
let history: [[String: Any]] = [
    ["role": "user", "content": "open"],
    ["role": "assistant", "content": "", "tool_calls": [call("a", "tap"), call("lost", "tap")], "thoughts": [["type": "thinking", "thinking": "", "signature": "s"]]],
    ["role": "tool", "tool_call_id": "a", "content": "ok."], picture]
let body = ClaudeWire.body(model: "claude-sonnet-5-6", system: "s", tools: [["type": "function", "name": "tap", "description": "d", "parameters": ["type": "object"]]], messages: history, effort: "low")
let turns = body["messages"] as! [[String: Any]]
check(JSONSerialization.isValidJSONObject(body), "valid JSON")
check(turns.map { $0["role"] as! String } == ["user", "assistant", "user"], "roles take turns")
let made = turns[1]["content"] as! [[String: Any]], got = turns[2]["content"] as! [[String: Any]]
check(made.map { $0["type"] as! String } == ["tool_use"], "no thoughts, step without a result left out")
check(got.map { $0["type"] as! String } == ["tool_result", "text", "image"], "result before the picture")
check(got[0]["cache_control"] != nil && got[2]["cache_control"] == nil, "only the lasting part is cached")
check((body["output_config"] as? [String: String])?["effort"] == "low" && body["temperature"] == nil, "effort")

var reader = ClaudeWire.Reader()
func feed(_ json: String) -> (String?, [ClaudeWire.Reader.Call]) { let r = try! reader.read(try! JSONSerialization.jsonObject(with: Data(json.utf8)) as! [String: Any]); return (r.text, r.calls) }
_ = feed(#"{"type":"message_start","message":{"usage":{"input_tokens":1000,"cache_read_input_tokens":2000,"output_tokens":1}}}"#)
_ = feed(#"{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":"","signature":""}}"#)
_ = feed(#"{"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"abc"}}"#)
_ = feed(#"{"type":"content_block_stop","index":0}"#)
let start = feed(#"{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"t1","name":"tap","input":{}}}"#).1
let delta = feed(#"{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"x\":2}"}}"#).1
_ = feed(#"{"type":"message_delta","usage":{"output_tokens":100}}"#)
check(start.first?.index == 0 && start.first?.id == "t1" && delta.first?.arguments == "{\"x\":2}", "steps from the stream")
check(ClaudeWire.complaint(Data(#"{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low"}}"#.utf8)) == "Your credit balance is too low" && ClaudeWire.complaint(Data("x".utf8)) == nil, "reason for a refusal")
check(abs(ClaudeWire.dollars("claude-sonnet-5-6", reader.usage) - 0.0032) < 1e-9, "cost")
print("All good")
