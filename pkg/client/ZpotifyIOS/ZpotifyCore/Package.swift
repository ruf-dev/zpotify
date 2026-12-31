// swift-tools-version: 5.9
import PackageDescription
let package = Package(name: "ZpotifyCore", platforms: [.iOS(.v17), .macOS(.v13)], products: [.library(name: "ZpotifyCore", targets: ["ZpotifyCore"])], targets: [.target(name: "ZpotifyCore"), .testTarget(name: "ZpotifyCoreTests", dependencies: ["ZpotifyCore"])], swiftLanguageVersions: [.v5])
