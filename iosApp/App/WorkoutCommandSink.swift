import StochasticStrengthKit

/// App side of WorkoutButtonIntent: Kotlin maps the id to a WorkoutCommand.
enum WorkoutCommandSink {
    static func send(_ action: String) {
        IosApp.shared.send(action: action)
    }
}
