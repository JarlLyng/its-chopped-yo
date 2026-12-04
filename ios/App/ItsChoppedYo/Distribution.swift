import Foundation
import StoreKit

/// Where this build came from, for the few things that differ between test builds and the App Store.
/// A test build is a TestFlight build or any other build that is not from the App Store, such as one
/// run from Xcode. Only App Store builds are production, and only once approved: App Review runs the
/// app in the sandbox too, so a build under review counts as a test build as well. Never let this
/// unlock Pro in a build sent for review (AGENTS.md).
enum Distribution {
    /// A first guess from the receipt's file name, available at once. It is not reliable on recent
    /// iOS (in TestFlight build 0.1 (2) it did not open Pro), so `isTestBuild()` decides.
    static let receiptSaysTest: Bool = {
        #if targetEnvironment(simulator)
        return true
        #else
        return Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt"
        #endif
    }()

    /// Asks StoreKit where the app came from: the app transaction's environment is sandbox for
    /// TestFlight and xcode for a build from Xcode. Falls back to the receipt's file name when StoreKit
    /// has no verified answer.
    static func isTestBuild() async -> Bool {
        #if targetEnvironment(simulator)
        return true
        #else
        guard let result = try? await AppTransaction.shared,
              case .verified(let transaction) = result else { return receiptSaysTest }
        return transaction.environment != .production
        #endif
    }
}
