// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "PocketStudio",
    platforms: [
        .iOS(.v16),
        .macOS(.v13)
    ],
    products: [
        .library(
            name: "PocketStudioKit",
            targets: ["PocketStudioKit"]
        ),
        .executable(
            name: "PocketStudioTests",
            targets: ["PocketStudioTests"]
        )
    ],
    targets: [
        .target(
            name: "PocketStudioKit",
            dependencies: [],
            path: "Sources/PocketStudioKit"
        ),
        .executableTarget(
            name: "PocketStudioTests",
            dependencies: ["PocketStudioKit"],
            path: "Sources/PocketStudioTests"
        ),
        .testTarget(
            name: "PocketStudioKitTests",
            dependencies: ["PocketStudioKit"],
            path: "Tests/PocketStudioKitTests"
        )
    ]
)
