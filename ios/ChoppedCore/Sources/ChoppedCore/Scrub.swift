import Foundation

/// Keeps the user's content out of crash reports (AGENTS.md, "Telemetry"): sample file names and
/// paths become "<path>" in messages, exception values and breadcrumbs. The same rules as Scrub.kt,
/// so a report reads the same from both apps. Never applied to audio.
public enum Scrub {
    private static let rules: [(NSRegularExpression, String)] = [
        // content:// and file:// URLs, up to a space or a quote.
        (try! NSRegularExpression(pattern: #"(?:content|file)://[^\s"'<>]+"#), "<path>"),
        // Absolute paths with at least two parts: /a/b, /var/mobile/x.wav.
        (try! NSRegularExpression(pattern: #"(?<![\w.:])/(?:[^\s"'<>/]+/)+[^\s"'<>]*"#), "<path>"),
        // A bare audio file name, as far back as the last space or slash.
        (try! NSRegularExpression(pattern: #"[^\s"'<>/]+\.(?:[Ww][Aa][Vv][Ee]?|[Aa][Ii][Ff][FfCc]?)(?![\w])"#), "<path>"),
    ]

    /// The text with every file name and path replaced by "<path>".
    public static func paths(_ text: String) -> String {
        var s = text
        for (re, with) in rules {
            s = re.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: with)
        }
        return s
    }
}
