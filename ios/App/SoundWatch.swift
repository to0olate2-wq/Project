import AVFoundation
import Foundation

/// What the iPhone does to the sound while something plays, answered the way its own apps do: a call or Siri pauses it
/// and it goes on afterwards; headphones pulled out (or a speaker gone) pause it, so it never bursts out loud.
@MainActor
final class SoundWatch {
    static let shared = SoundWatch()

    /// What is being heard now: the player's page, or the bar's channel.
    private(set) weak var model: PlayerModel?
    private var goesOn = false
    /// Interrupted now: standing still is not the provider's fault.
    private(set) var interrupted = false

    private init() {
        let c = NotificationCenter.default
        c.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { n in
            let kind = (n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init)
            let o = AVAudioSession.InterruptionOptions(rawValue: n.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
            // iOS says this too of an app it had put to sleep: nothing interrupted what plays now.
            if (n.userInfo?[AVAudioSessionInterruptionReasonKey] as? UInt) == AVAudioSession.InterruptionReason.appWasSuspended.rawValue { return }
            MainActor.assumeIsolated { SoundWatch.shared.interruption(kind, resumes: o.contains(.shouldResume)) }
        }
        c.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { n in
            let why = (n.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt).flatMap(AVAudioSession.RouteChangeReason.init)
            guard why == .oldDeviceUnavailable else { return }
            MainActor.assumeIsolated { SoundWatch.shared.unplugged() }
        }
    }

    func follow(_ m: PlayerModel) {
        model = m
        goesOn = false
        interrupted = false
    }

    func forget(_ m: PlayerModel) {
        if model === m { model = nil; goesOn = false }
    }

    func interruption(_ kind: AVAudioSession.InterruptionType?, resumes: Bool) {
        switch kind {
        case .began:
            interrupted = true
            // (Apple's player may have paused itself already.)
            goesOn = model.map { $0.meansToPlay || $0.playing } ?? false
            if goesOn { model?.pause() }
        case .ended:
            interrupted = false
            guard goesOn, resumes else { goesOn = false; return }
            goesOn = false
            try? AVAudioSession.sharedInstance().setActive(true)
            model?.resume()
        default: break
        }
    }

    /// The app is on the screen again (iOS doesn't promise to say when an interruption is over).
    func back() { interrupted = false }

    func unplugged() {
        goesOn = false
        LivePreview.now?.hush()
        guard let m = model, m.meansToPlay else { return }
        m.pause()
    }
}
