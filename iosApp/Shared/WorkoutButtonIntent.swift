import AppIntents

/// One Live Activity button. `action` is a Kotlin LiveActivityButtons id. As a LiveActivityIntent,
/// perform() runs in the app's process, where WorkoutCommandSink hands the id to Kotlin; the
/// extension only needs the type to build the button.
struct WorkoutButtonIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Workout button"
    static var isDiscoverable: Bool = false

    @Parameter(title: "Action") var action: String

    init() {}

    init(action: String) {
        self.action = action
    }

    func perform() async throws -> some IntentResult {
        WorkoutCommandSink.send(action)
        return .result()
    }
}
