import StoreKitTest
import Testing
@testable import ItsChoppedYo

/// The Pro purchase against Pro.storekit, a local test store: nothing is charged and nothing
/// reaches App Store Connect.
@MainActor
@Suite(.serialized)
struct StoreTests {
    let session: SKTestSession

    init() throws {
        session = try SKTestSession(configurationFileNamed: "Pro")
        session.disableDialogs = true
        session.clearTransactions()
        UserDefaults.standard.removeObject(forKey: "ownsPro")
    }

    @Test func loadsTheProductAndItsPrice() async {
        let store = Store()
        await store.loadProduct()
        #expect(store.product?.id == Store.proID)
        #expect(store.price != nil)
        #expect(!store.ownsPro)
    }

    @Test func buyingUnlocksPro() async {
        let store = Store()
        await store.loadProduct()
        await store.buy()
        #expect(store.ownsPro)
        #expect(store.status == .idle)
        // The answer is kept, so the next launch opens Pro at once.
        #expect(UserDefaults.standard.bool(forKey: "ownsPro"))
    }

    @Test func aRefundLocksProAgain() async throws {
        let store = Store()
        await store.loadProduct()
        await store.buy()
        #expect(store.ownsPro)
        let transaction = try #require(session.allTransactions().first { $0.productIdentifier == Store.proID })
        try session.refundTransaction(identifier: transaction.identifier)
        // The refund reaches the store through Transaction.updates, or through a fresh look. In the
        // test store a fresh look can still see the purchase for a moment, so give it some time.
        await store.refreshEntitlement()
        for _ in 0..<60 where store.ownsPro {
            try await Task.sleep(for: .milliseconds(500))
        }
        #expect(!store.ownsPro)
    }

    @Test func aNewInstallFindsAnEarlierPurchase() async throws {
        _ = try await session.buyProduct(identifier: Store.proID)
        UserDefaults.standard.removeObject(forKey: "ownsPro")
        let store = Store()
        await store.refreshEntitlement()
        #expect(store.ownsPro)
    }

    @Test func overlappingLoadsShareOneAnswer() async {
        let store = Store()
        async let a: Void = store.loadProduct()
        async let b: Void = store.loadProduct()
        _ = await (a, b)
        await store.buy()
        #expect(store.product != nil)
        #expect(store.ownsPro)
    }

    @Test func nothingBoughtStaysLocked() async {
        let store = Store()
        await store.refreshEntitlement()
        #expect(!store.ownsPro)
    }
}
