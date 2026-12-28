import XCTest

/// Opens each screen (scripts/audit-screens.txt) and prints what Apple's accessibility check finds on it.
final class AuditUI: XCTestCase {
    func testEveryScreen() throws {
        continueAfterFailure = true
        let list = try String(contentsOf: XCTUnwrap(Bundle(for: Self.self).url(forResource: "audit-screens", withExtension: "txt")), encoding: .utf8)
        for line in list.split(separator: "\n") where !line.hasPrefix("#") {
            // name | arguments, those with spaces in quotes
            let parts = line.split(separator: "|", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces) }
            guard parts.count == 2 else { continue }
            let app = XCUIApplication()
            var args: [String] = [], quoted = false, word = ""
            for c in parts[1] {
                if c == "\"" { quoted.toggle(); continue }
                if c == " " && !quoted { if !word.isEmpty { args.append(word); word = "" } } else { word.append(c) }
            }
            if !word.isEmpty { args.append(word) }
            app.launchArguments = args
            app.launch()
            Thread.sleep(forTimeInterval: 9)
            var said = Set<String>()
            do {
                try app.performAccessibilityAudit { issue in
                    let e = issue.element
                    let f = e?.frame ?? .zero
                    let s = "\(issue.compactDescription) · \(e.map { "\($0.elementType.rawValue) \"\($0.label.prefix(60))\"" } ?? "?") · \(Int(f.minX)),\(Int(f.minY)) \(Int(f.width))x\(Int(f.height))"
                    if said.insert(s).inserted { print("AUDIT \(parts[0]): \(s)") }
                    return true
                }
            } catch { print("AUDIT \(parts[0]): couldn't: \(error.localizedDescription)") }
            print("AUDIT \(parts[0]): done, \(said.count)")
        }
    }
}
