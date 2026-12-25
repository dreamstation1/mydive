import AVFAudio
import Foundation
import Speech

/// Apple's own speech recognition. It costs nothing. Where iOS has the language
/// on the phone, the voice never leaves it.
final class RouterEars: @unchecked Sendable {
    struct Words: Sendable { let text: String; let final: Bool; let finished: Double }
    static let language = "flight.speechLanguage"
    /// How long a pause ends a sentence, and one that sounds complete.
    private static let pause = 0.8, short = 0.5
    /// After this the answer is prepared, but nothing is touched yet.
    private static let hint = 0.3

    let mayRetry = true
    private let queue = DispatchQueue(label: "ears")
    private let format = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 16_000, channels: 1, interleaved: false)!
    private let recognizer: SFSpeechRecognizer?
    private let heard: AsyncThrowingStream<Words, Error>
    private let feed: AsyncThrowingStream<Words, Error>.Continuation
    private var source: AsyncThrowingStream<Words, Error>.Iterator
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var timer: DispatchSourceTimer?
    /// Answers from a recognition that was already closed don't count.
    private var round = 0
    private var hinted = false
    private var text = "", changed = 0.0, began = 0.0, failures = 0, closed = false
    private var now: Double { ProcessInfo.processInfo.systemUptime }

    init() {
        let id = UserDefaults.standard.string(forKey: Self.language) ?? "ko-KR"
        recognizer = SFSpeechRecognizer(locale: Locale(identifier: id))
        (heard, feed) = AsyncThrowingStream.makeStream(of: Words.self)
        source = heard.makeAsyncIterator()
    }

    static func ask() async -> Bool {
        if SFSpeechRecognizer.authorizationStatus() == .authorized { return true }
        return await withCheckedContinuation { reply in
            SFSpeechRecognizer.requestAuthorization { reply.resume(returning: $0 == .authorized) }
        }
    }
    func open() async throws {
        guard await Self.ask() else {
            throw FlightFault.service("Allow Speech Recognition for this app in Settings → Privacy & Security.", by: "speech recognition")
        }
        guard let recognizer, recognizer.isAvailable else {
            throw FlightFault.service("Speech recognition isn’t available right now. Turn on Dictation in Settings → General → Keyboard.", by: "speech recognition")
        }
        queue.sync {
            begin()
            let timer = DispatchSource.makeTimerSource(queue: queue)
            timer.schedule(deadline: .now() + 0.1, repeating: 0.1)
            timer.setEventHandler { [weak self] in self?.tick() }
            timer.resume()
            self.timer = timer
        }
    }
    func send(_ sound: Data) {
        queue.async { [self] in
            let count = sound.count / 2
            guard !closed, count > 0, let request, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(count)),
                  let out = buffer.floatChannelData?[0] else { return }
            buffer.frameLength = AVAudioFrameCount(count)
            sound.withUnsafeBytes { raw in
                let samples = raw.bindMemory(to: Int16.self)
                for index in 0..<count { out[index] = Float(Int16(littleEndian: samples[index])) / 32_768 }
            }
            request.append(buffer)
        }
    }
    /// Nil when it was closed on purpose.
    func next() async throws -> Words? { try await source.next() }
    func close() {
        queue.async { [self] in
            closed = true
            timer?.cancel(); timer = nil
            end()
            feed.finish()
        }
    }

    // MARK: On the queue

    private func begin() {
        guard !closed, let recognizer else { return }
        round += 1
        text = ""
        hinted = false
        began = now
        changed = now
        let current = round
        let next = SFSpeechAudioBufferRecognitionRequest()
        next.shouldReportPartialResults = true
        next.taskHint = .dictation
        next.contextualStrings = KoreanTalk.spoken
        if recognizer.supportsOnDeviceRecognition { next.requiresOnDeviceRecognition = true }
        request = next
        task = recognizer.recognitionTask(with: next) { [weak self] result, error in
            let words = result?.bestTranscription.formattedString, last = result?.isFinal == true
            self?.queue.async { self?.got(words, last: last, failed: error != nil, round: current) }
        }
    }
    private func end() {
        round += 1
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
    }
    private func got(_ words: String?, last: Bool, failed: Bool, round current: Int) {
        guard !closed, current == round else { return }
        if let words, !words.isEmpty, words != text {
            text = words
            hinted = false
            changed = now
            failures = 0
            if !last { feed.yield(Words(text: words, final: false, finished: 0)) }
        }
        guard last || failed else { return }
        // Silence ends a recognition with an error too. That is ordinary.
        if failed, text.isEmpty, now - began < 0.7 { failures += 1 } else { failures = 0 }
        commit()
        guard failures < 6 else {
            feed.finish(throwing: FlightFault.service("Speech recognition keeps stopping.", by: "speech recognition"))
            return
        }
        end()
        queue.asyncAfter(deadline: .now() + 0.15 * Double(failures)) { [weak self] in self?.begin() }
    }
    private func tick() {
        guard !closed, request != nil else { return }
        if !text.isEmpty {
            let quiet = now - changed
            if quiet >= (KoreanTalk.complete(text) ? Self.short : Self.pause) { commit(); end(); begin() }
            else if quiet >= Self.hint, !hinted {
                hinted = true
                feed.yield(Words(text: text, final: false, finished: 0.6))
            }
        }
        // A long silence would otherwise reach the limit of one recognition.
        else if now - began > 50 { end(); begin() }
    }
    private func commit() {
        guard !text.isEmpty else { return }
        feed.yield(Words(text: text, final: true, finished: 1))
        text = ""
    }
}
