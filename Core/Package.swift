// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "EvidentaCore",
    platforms: [.iOS("26.0"), .macOS(.v14)],
    products: [.library(name: "EvidentaCore", targets: ["EvidentaCore"])],
    targets: [
        .target(name: "EvidentaCore"),
        .testTarget(name: "EvidentaCoreTests", dependencies: ["EvidentaCore"]),
    ]
)
