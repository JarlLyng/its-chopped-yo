import Foundation

/// Where this build came from, for the few things that differ between test builds and the App Store.
enum Distribution {
    /// A TestFlight build (or any other build that is not from the App Store, such as one run from
    /// Xcode): its receipt is the sandbox one. Only App Store builds have a production receipt, and
    /// only once approved: App Review runs the app in the sandbox too, so this is true there as well.
    /// Never let it unlock Pro in a build sent for review (AGENTS.md).
    static let isTestBuild: Bool = {
        #if targetEnvironment(simulator)
        return true
        #else
        return Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt"
        #endif
    }()
}
