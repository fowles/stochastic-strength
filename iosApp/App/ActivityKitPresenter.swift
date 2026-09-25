import ActivityKit
import Foundation
import os
import StochasticStrengthKit

/// LiveActivityPresenter over ActivityKit. Kotlin (LiveActivityCollector) decides what to show and
/// when; this only talks to ActivityKit. Calls are chained so a request can't race the update
/// behind it into a second activity. An activity a dead process left behind is reused, not duplicated.
final class ActivityKitPresenter: NSObject, LiveActivityPresenter {
    private let log = os.Logger(subsystem: "io.github.fowles.stochastic-strength", category: "liveactivity")
    private var last: Task<Void, Never>?

    func update(content: LiveActivityContent) {
        let state = WorkoutActivityAttributes.ContentState(content)
        enqueue { [log] in
            let activityContent = ActivityContent(state: state, staleDate: nil)
            if let current = Activity<WorkoutActivityAttributes>.activities.first {
                await current.update(activityContent)
            } else if ActivityAuthorizationInfo().areActivitiesEnabled {
                do {
                    _ = try Activity.request(attributes: WorkoutActivityAttributes(), content: activityContent)
                } catch {
                    log.error("Live Activity request failed: \(String(describing: error), privacy: .public)")
                }
            }
        }
    }

    func end() {
        enqueue {
            for activity in Activity<WorkoutActivityAttributes>.activities {
                await activity.end(nil, dismissalPolicy: .immediate)
            }
        }
    }

    private func enqueue(_ work: @escaping () async -> Void) {
        let previous = last
        last = Task {
            await previous?.value
            await work()
        }
    }
}

extension WorkoutActivityAttributes.ContentState {
    init(_ content: LiveActivityContent) {
        self.init(
            kind: content.kind.name,
            title: content.title,
            subtitle: content.subtitle,
            countdownEnd: content.countdownEndEpochMs.map { Date(timeIntervalSince1970: Double($0.int64Value) / 1000) },
            buttons: content.buttons.map { .init(id: $0.id, label: $0.label) }
        )
    }
}
