import SwiftUI
import UIKit

/// Swipe from the left edge to go back works on every pushed page, also where a page hides its title bar or a
/// page's own swipes (the TV guide's hours) sit on top: the navigation controller's back swipe starts whenever
/// there is a page to go back to.
extension UINavigationController: @retroactive UIGestureRecognizerDelegate {
    override open func viewDidLoad() {
        super.viewDidLoad()
        interactivePopGestureRecognizer?.delegate = self
    }

    public func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
        g === interactivePopGestureRecognizer ? viewControllers.count > 1 : true
    }

    /// The back swipe wins over a page's own sideways swipes when it starts at the edge.
    public func gestureRecognizer(_ g: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
        g === interactivePopGestureRecognizer
    }
}

/// A strip along the leading edge of a full-screen page (the player) that closes it with a swipe inward, as a
/// pushed page goes back; the page follows the finger. Right-to-left layouts use the right edge.
struct EdgeSwipeToClose: ViewModifier {
    var on = true
    let close: () -> Void
    @GestureState private var drag: CGFloat = 0
    @Environment(\.layoutDirection) private var direction

    func body(content: Content) -> some View {
        let sign: CGFloat = direction == .rightToLeft ? -1 : 1
        content
            .offset(x: drag * sign)
            .overlay(alignment: .leading) {
                Color.clear
                    .frame(width: 24)
                    .frame(maxHeight: .infinity)
                    .contentShape(Rectangle())
                    .allowsHitTesting(on)
                    .gesture(
                        DragGesture(minimumDistance: 8, coordinateSpace: .global)
                            .updating($drag) { v, state, _ in state = max(0, v.translation.width * sign) }
                            .onEnded { v in
                                let moved = v.translation.width * sign
                                let flung = v.predictedEndTranslation.width * sign
                                if moved > 90 || flung > 220 { close() }
                            }
                    )
                    .accessibilityHidden(true)
            }
            .animation(.interactiveSpring(), value: drag)
    }
}
