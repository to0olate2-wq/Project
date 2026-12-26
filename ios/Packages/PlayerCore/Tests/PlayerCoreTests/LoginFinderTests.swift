import XCTest
@testable import PlayerCore

final class LoginFinderTests: XCTestCase {
    private let login = FoundLogin.xtream(server: "http://tv.example.com:8080", user: "ahmed", pass: "s3cret!")

    func testALongLink() {
        XCTAssertEqual(FoundLogin.find(in: "http://tv.example.com:8080/get.php?username=ahmed&password=s3cret!&type=m3u_plus&output=ts"), login)
        XCTAssertEqual(FoundLogin.find(in: "Welcome! Your line:\nM3U: http://tv.example.com:8080/get.php?username=ahmed&password=s3cret!&type=m3u\nEnjoy"), login)
    }

    func testAMessage() {
        XCTAssertEqual(FoundLogin.find(in: "Server: http://tv.example.com:8080\nUsername: ahmed\nPassword: s3cret!"), login)
        XCTAssertEqual(FoundLogin.find(in: "🔥 HOST ➤ tv.example.com:8080\nUSER ➤ ahmed\nPASS ➤ s3cret!\nEXP ➤ 2027"), login)
        XCTAssertEqual(FoundLogin.find(in: "URL = http://tv.example.com\nPort = 8080\nuser = ahmed\npass = s3cret!"), login)
    }

    func testInArabic() {
        XCTAssertEqual(FoundLogin.find(in: "السيرفر: http://tv.example.com:٨٠٨٠\nاسم المستخدم: ahmed\nكلمة المرور: \u{200F}s3cret!"), login)
        XCTAssertEqual(FoundLogin.find(in: "اليوزر : ahmed\nالباسورد : s3cret!\nالهوست : tv.example.com:8080"), login)
    }

    func testThreeLines() {
        XCTAssertEqual(FoundLogin.find(in: "tv.example.com:8080\nahmed\ns3cret!"), login)
    }

    func testAPortalAndALink() {
        XCTAssertEqual(FoundLogin.find(in: "Portal: http://p.example.com/c/\nMAC: 00:1a:79:aa:bb:0c"), .portal(url: "http://p.example.com/c/", mac: "00:1A:79:AA:BB:0C"))
        XCTAssertEqual(FoundLogin.find(in: "here https://example.com/list.m3u8."), .link("https://example.com/list.m3u8"))
        XCTAssertNil(FoundLogin.find(in: "hello, how are you?"))
    }
}
