import Foundation
import Observation
import StoreKit

/// The one purchase in the app: Pro, a one-time, non-consumable in-app purchase (the owner,
/// 2026-12-04: free download, Pro paid for once, no subscription), shared through Family Sharing
/// (the owner, 2026-12-12; it cannot be turned off again in App Store Connect). A family member's
/// shared purchase is in `currentEntitlements` like one's own. StoreKit 2 keeps the purchase on
/// the phone and in the user's Apple account; the app sends nothing anywhere about it.
///
/// Every build asks StoreKit, App Review's and TestFlight's included, so a tester buys Pro in the
/// sandbox like anyone else and never gets it for free (AGENTS.md). A run from Xcode uses
/// `Pro.storekit` (the scheme's StoreKit configuration) and buys nothing real.
@MainActor
@Observable
final class Store {
    /// The product's ID in App Store Connect. Permanent once the product is made there.
    static let proID = "com.iamjarl.itschoppedyo.pro"

    /// What the Pro sheet's bottom line says.
    enum Status: Equatable {
        case idle
        case loading
        case buying
        case restoring
        /// Ask to Buy, or a payment that needs another step: Pro opens when it is approved.
        case pending
        case failed(String)
    }

    /// The product, with its price in the user's own currency, once the App Store has answered.
    private(set) var product: Product?
    /// Whether this Apple account owns Pro. Starts from the last answer, so Pro is open at once on
    /// a phone that bought it, and StoreKit settles it just after launch.
    private(set) var ownsPro: Bool {
        didSet { UserDefaults.standard.set(ownsPro, forKey: Self.ownedKey) }
    }
    private(set) var status = Status.idle

    private static let ownedKey = "ownsPro"
    @ObservationIgnored private var updates: Task<Void, Never>?
    @ObservationIgnored private var productLoad: Task<Void, Never>?
    /// Counts every change StoreKit has told us about, so a slow look at the entitlements that
    /// started before a purchase or a refund cannot overwrite what that purchase or refund said.
    @ObservationIgnored private var changes = 0

    init() {
        ownsPro = UserDefaults.standard.bool(forKey: Self.ownedKey)
        // Purchases made on another device, Ask to Buy approvals and refunds arrive here.
        updates = Task { [weak self] in
            for await result in Transaction.updates {
                guard let self else { return }
                await self.handleUpdate(result)
            }
        }
        Task { [weak self] in
            await self?.refreshEntitlement()
            await self?.loadProduct()
        }
    }

    isolated deinit { updates?.cancel() }

    /// The price as the App Store shows it, such as "$4.99" or "39,00 kr.".
    var price: String? { product?.displayPrice }

    /// Asks the App Store for the product and its price. Called at launch and again each time the
    /// Pro sheet opens, so a phone that was offline at launch gets the price once it is back online.
    /// Calls that overlap wait for the same answer.
    func loadProduct() async {
        if product != nil { return }
        if let productLoad { return await productLoad.value }
        let load = Task { await self.fetchProduct() }
        productLoad = load
        await load.value
        productLoad = nil
    }

    private func fetchProduct() async {
        if status == .idle || isFailed { status = .loading }
        let answer: Status
        do {
            product = try await Product.products(for: [Self.proID]).first
            answer = product == nil ? .failed("Pro isn't available right now. Try again later.") : .idle
        } catch {
            answer = .failed("Couldn't reach the App Store. Check the connection and try again.")
        }
        if status == .loading { status = answer }
    }

    private var isFailed: Bool {
        if case .failed = status { return true }
        return false
    }

    /// Buys Pro. The sheet passes SwiftUI's purchase action, which shows the App Store's sheet over
    /// the right window; tests use the product's own purchase.
    func buy(using purchase: (Product) async throws -> Product.PurchaseResult = { try await $0.purchase() }) async {
        if product == nil { await loadProduct() }
        guard let product else { return }
        status = .buying
        do {
            switch try await purchase(product) {
            case .success(.verified(let transaction)):
                await transaction.finish()
                changes += 1
                ownsPro = transaction.revocationDate == nil
                status = ownsPro ? .idle : .failed("The purchase couldn't be verified.")
            case .success(.unverified):
                status = .failed("The purchase couldn't be verified.")
            case .pending:
                status = .pending
            case .userCancelled:
                status = .idle
            @unknown default:
                status = .idle
            }
        } catch {
            status = .failed("The purchase didn't go through. Try again.")
        }
    }

    /// Restore purchase: syncs with the App Store, which may ask the user to sign in.
    func restore() async {
        status = .restoring
        do {
            try await AppStore.sync()
        } catch {
            status = .failed("Couldn't reach the App Store. Check the connection and try again.")
            return
        }
        await refreshEntitlement()
        status = ownsPro ? .idle : .failed("No Pro purchase found for this Apple account.")
    }

    /// Asks StoreKit whether this account owns Pro now: a refunded or revoked purchase does not count.
    func refreshEntitlement() async {
        let start = changes
        var owns = false
        for await result in Transaction.currentEntitlements {
            if case .verified(let t) = result, t.productID == Self.proID, t.revocationDate == nil {
                owns = true
            }
        }
        // Something newer arrived while this looked: that answer stands, and this one is dropped.
        guard changes == start else { return }
        ownsPro = owns
    }

    /// A change from outside the app's own purchase: approved, bought elsewhere, refunded or revoked.
    private func handleUpdate(_ result: VerificationResult<Transaction>) async {
        guard case .verified(let t) = result, t.productID == Self.proID else { return }
        await t.finish()
        changes += 1
        ownsPro = t.revocationDate == nil
        if ownsPro, status == .pending { status = .idle }
    }
}
