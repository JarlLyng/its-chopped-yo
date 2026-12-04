import Foundation

/// Where this build came from, for the few things that differ between test builds and the App Store.
enum Distribution {
    /// A TestFlight build (or any other build that is not from the App Store, such as one run from
    /// Xcode): its receipt is the sandbox one. Only App Store builds have a production receipt.
    static let isTestBuild: Bool = {
        #if targetEnvironment(simulator)
        return true
        #else
        return Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt"
        #endif
    }()
}
