import AVFoundation
import Foundation
import Observation
import ReplayKit
import Speech

/// Live captions (Android's auto captions): what's said on the channel, turned into words on this iPhone as it
/// plays. The app's own sound is read with ReplayKit's in-app capture (no microphone, nothing saved; iOS asks
/// once and shows its recording mark while it runs) and Apple's speech recognition works on it on the iPhone
/// itself: when the iPhone can't do a language on the device, captions don't start rather than send the sound out.
@MainActor
@Observable
final class LiveCaptions {
    static let shared = LiveCaptions()

    /// The languages offered, as (locale, name).
    static let languages: [(String, String)] = [("en-US", "English"), ("ar-SA", "Arabic")]

    private(set) var language: String?
    /// The last words said, a line or two.
    private(set) var text = ""
    var problem: String?
    var on: Bool { language != nil }

    @ObservationIgnored private let sink = Sink()
    private var recognizer: SFSpeechRecognizer?
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var startedAt = Date()
    private var clearer: Task<Void, Never>?

    func start(_ locale: String) async {
        stop()
        problem = nil
        let allowed = await withCheckedContinuation { (c: CheckedContinuation<Bool, Never>) in
            SFSpeechRecognizer.requestAuthorization { c.resume(returning: $0 == .authorized) }
        }
        guard allowed else {
            problem = "Live captions need Speech Recognition. Allow it for The Player in the \(Device.word)'s Settings."
            return
        }
        guard let r = SFSpeechRecognizer(locale: Locale(identifier: locale)), r.isAvailable else {
            problem = "This \(Device.word) can't make captions in that language right now."
            return
        }
        guard r.supportsOnDeviceRecognition else {
            problem = "This \(Device.word) can't make captions in that language on the device, and the sound never leaves it."
            return
        }
        recognizer = r
        language = locale
        newRequest()
        let recorder = RPScreenRecorder.shared()
        recorder.isMicrophoneEnabled = false
        do {
            let sink = self.sink
            try await recorder.startCapture { buffer, type, error in
                // Audio comes on ReplayKit's queue; the request takes buffers from any thread.
                guard error == nil, type == .audioApp else { return }
                sink.append(buffer)
            }
        } catch {
            language = nil
            stopRecognition()
            problem = "Live captions couldn't start: iOS didn't allow reading the app's sound."
        }
    }

    func stop() {
        guard on || task != nil else { return }
        language = nil
        text = ""
        clearer?.cancel()
        stopRecognition()
        if RPScreenRecorder.shared().isRecording {
            RPScreenRecorder.shared().stopCapture { _ in }
        }
    }

    private func newRequest() {
        task?.cancel()
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.requiresOnDeviceRecognition = true
        req.shouldReportPartialResults = true
        req.addsPunctuation = true
        req.taskHint = .dictation
        request = req
        sink.set(req)
        startedAt = Date()
        task = recognizer?.recognitionTask(with: req) { [weak self] result, error in
            let words = result?.bestTranscription.formattedString
            let final = result?.isFinal ?? false
            Task { @MainActor in
                // Only the request of the moment counts: a cancelled one says so with an error too.
                guard let self, self.on, self.request === req else { return }
                if let words { self.show(words) }
                // A request ends on a pause, an error or after a while: the next one starts at once.
                if final || error != nil || Date().timeIntervalSince(self.startedAt) > 50 { self.newRequest() }
            }
        }
    }

    private func stopRecognition() {
        sink.set(nil)
        request?.endAudio()
        task?.cancel()
        task = nil
        request = nil
    }

    /// The end of what was said: about two lines, cut at a word.
    private func show(_ all: String) {
        let words = all.split(separator: " ")
        var out: [Substring] = []
        var length = 0
        for w in words.reversed() {
            if length + w.count > 84 { break }
            out.insert(w, at: 0)
            length += w.count + 1
        }
        text = out.joined(separator: " ")
        clearer?.cancel()
        clearer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(4))
            if !Task.isCancelled { self?.text = "" }
        }
    }
}

/// Where ReplayKit's audio goes: the recognition request of the moment, behind a lock.
private final class Sink: @unchecked Sendable {
    private let lock = NSLock()
    private var request: SFSpeechAudioBufferRecognitionRequest?

    func set(_ r: SFSpeechAudioBufferRecognitionRequest?) {
        lock.lock(); request = r; lock.unlock()
    }

    func append(_ buffer: CMSampleBuffer) {
        lock.lock(); let r = request; lock.unlock()
        r?.appendAudioSampleBuffer(buffer)
    }
}
