import ActivityKit
import Foundation

/// The workout Live Activity's data. Compiled into the app and the widget extension; the extension
/// links no Kotlin, so everything it shows arrives in ContentState.
struct WorkoutActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        struct ActionButton: Codable, Hashable {
            /// A Kotlin LiveActivityButtons id, sent back through WorkoutButtonIntent.
            var id: String
            var label: String
        }

        /// A Kotlin LiveActivityKind name: "Warmup", "Set", "TimedSet" or "Rest".
        var kind: String
        var title: String
        var subtitle: String
        var countdownEnd: Date?
        var buttons: [ActionButton]

        var symbol: String {
            switch kind {
            case "Rest": return "timer"
            case "Warmup": return "flame"
            case "TimedSet": return "stopwatch"
            default: return "dumbbell"
            }
        }
    }
}
