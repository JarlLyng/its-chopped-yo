import ChoppedCore
import Foundation
import Sentry

/// Anonymous crash reports, the owner's decision (AGENTS.md, "Telemetry"): errors and crashes only,
/// no sessions, no tracing, no feature counts, nothing that watches. Built after the hub's recipe
/// (`PROJECT_STANDARDS.md`, "Privacy-first") and WODrounds' Telemetry.swift. Anonymous is a recipe,
/// not Sentry's default, so everything here exists to keep any ID and the user's files off the
/// report. Without a DSN in the build the SDK never starts: nothing is sent and nothing is written.
/// The same rules as Telemetry.kt on Android.
enum Telemetry {
    /// The one user every install reports as.
    static let anonymousUser = "anonymous"

    /// Starts Sentry if the build has a whole DSN, and not under XCTest.
    static func start() {
        let env = ProcessInfo.processInfo.environment
        if env["XCTestConfigurationFilePath"] != nil || env["XCTestSessionIdentifier"] != nil { return }
        guard let dsn = dsn else { return }

        let options = Options()
        options.dsn = dsn
        options.environment = environment
        options.sendDefaultPii = false
        options.tracesSampleRate = 0
        // Crash reports only: no sessions, so no session `did` from the INSTALLATION file.
        options.enableAutoSessionTracking = false
        options.enableMetricKit = false
        // Nothing that watches: no screenshot of the user's files and no view hierarchy.
        options.attachScreenshot = false
        options.attachViewHierarchy = false
        options.beforeSend = { anonymize($0) }
        options.beforeBreadcrumb = { crumb in
            scrub(crumb)
            return crumb
        }
        SentrySDK.start(options: options)
        // Before any event, so nothing falls back to an installation ID.
        SentrySDK.setUser(User(userId: anonymousUser))
    }

    /// The DSN from the built Info.plist (`SentryDSN`, from the `SENTRY_DSN` build setting), or nil
    /// when the build has none or only part of one (an unescaped "//" in an xcconfig leaves "https:").
    static var dsn: String? {
        let raw = (Bundle.main.object(forInfoDictionaryKey: "SentryDSN") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return raw.hasPrefix("https://") && raw.contains("@") ? raw : nil
    }

    /// `production` only for App Store builds: simulator, debug and TestFlight runs are kept apart.
    static var environment: String {
        #if targetEnvironment(simulator)
        return "simulator"
        #elseif DEBUG
        return "debug"
        #else
        // Only a label on crash reports, never a reason to unlock anything. The receipt's file name
        // is a guess that recent iOS does not always give, so a TestFlight crash may say production.
        return Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt" ? "testflight" : "production"
        #endif
    }

    /// One shared user, no device ID or vendor-ID hash, no per-install container path, and no file
    /// names or paths in the message, the exception values or the breadcrumbs.
    static func anonymize(_ event: Event) -> Event {
        event.user = User(userId: anonymousUser)
        if var context = event.context {
            context["app"]?.removeValue(forKey: "device_app_hash")
            context["device"]?.removeValue(forKey: "id")
            event.context = context
        }
        if let m = event.message {
            event.message = SentryMessage(formatted: Scrub.paths(m.formatted))
        }
        for exception in event.exceptions ?? [] {
            if let value = exception.value { exception.value = Scrub.paths(value) }
        }
        for crumb in event.breadcrumbs ?? [] { scrub(crumb) }
        let stacktraces = (event.threads ?? []).map(\.stacktrace) + (event.exceptions ?? []).map(\.stacktrace) + [event.stacktrace]
        for frame in stacktraces.compactMap({ $0 }).flatMap(\.frames) {
            if let package = frame.package { frame.package = redactContainerPaths(package) }
        }
        for image in event.debugMeta ?? [] {
            if let codeFile = image.codeFile { image.codeFile = redactContainerPaths(codeFile) }
        }
        return event
    }

    /// No file names or paths in a breadcrumb's message or its string values. Each value is set by
    /// key, since the SDK is making the `data` setter read-only.
    private static func scrub(_ crumb: Breadcrumb) {
        if let m = crumb.message { crumb.message = Scrub.paths(m) }
        for (key, value) in crumb.data ?? [:] {
            if let text = value as? String { crumb.setData(value: Scrub.paths(text), key: key) }
        }
    }

    /// The UUID that replaces the container's own in every path.
    static let fixedContainerID = "00000000-0000-0000-0000-000000000000"

    /// The app's containers sit at `/Application/<UUID>/`, a UUID new on every install and update.
    /// It is replaced with a fixed one and the rest of the path stays, so Sentry still knows the
    /// app's own frames (the hub's recipe, Anvil #131).
    static func redactContainerPaths(_ text: String) -> String {
        text.replacingOccurrences(
            of: "/Application/[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}/",
            with: "/Application/\(fixedContainerID)/",
            options: .regularExpression
        )
    }
}
