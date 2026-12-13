// swift-tools-version: 5.9
// The Player's logic for iPhone (playlists, guide, matching), kept apart from the screens so it can be
// tested on its own with `swift test` on a Mac.
import PackageDescription

let package = Package(
    name: "PlayerCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "PlayerCore", targets: ["PlayerCore"]),
    ],
    targets: [
        .target(name: "PlayerCore"),
        .testTarget(
            name: "PlayerCoreTests",
            dependencies: ["PlayerCore"],
            resources: [.copy("Fixtures")]
        ),
    ]
)
