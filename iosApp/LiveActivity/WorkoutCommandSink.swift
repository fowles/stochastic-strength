/// Extension side of WorkoutButtonIntent. Never runs — a LiveActivityIntent performs in the app's
/// process — but lets the shared intent compile here without linking Kotlin.
enum WorkoutCommandSink {
    static func send(_ action: String) {}
}
