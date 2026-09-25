import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

@main
struct LiveActivityBundle: WidgetBundle {
    var body: some Widget {
        WorkoutLiveActivity()
    }
}

/// The workout on the lock screen and in the Dynamic Island. Tapping the body opens the app.
struct WorkoutLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: WorkoutActivityAttributes.self) { context in
            WorkoutActivityView(state: context.state)
                .padding(16)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Image(systemName: context.state.symbol)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    CountdownText(end: context.state.countdownEnd)
                }
                DynamicIslandExpandedRegion(.center) {
                    Text(context.state.title).font(.headline).lineLimit(1)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 8) {
                        if !context.state.subtitle.isEmpty {
                            Text(context.state.subtitle).font(.subheadline).lineLimit(1)
                        }
                        ActionRow(buttons: context.state.buttons)
                    }
                }
            } compactLeading: {
                Image(systemName: context.state.symbol)
            } compactTrailing: {
                CountdownText(end: context.state.countdownEnd).frame(maxWidth: 44)
            } minimal: {
                Image(systemName: context.state.symbol)
            }
        }
    }
}

struct WorkoutActivityView: View {
    let state: WorkoutActivityAttributes.ContentState

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Image(systemName: state.symbol)
                Text(state.title).font(.headline).lineLimit(1)
                Spacer()
                CountdownText(end: state.countdownEnd).font(.title3.bold())
            }
            if !state.subtitle.isEmpty {
                Text(state.subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            ActionRow(buttons: state.buttons)
        }
    }
}

/// A countdown to an end date; the system renders every tick, so ActivityKit needs no updates.
struct CountdownText: View {
    let end: Date?

    var body: some View {
        if let end {
            Text(timerInterval: Date.now...max(end, Date.now), countsDown: true)
                .monospacedDigit()
                .multilineTextAlignment(.trailing)
        }
    }
}

struct ActionRow: View {
    let buttons: [WorkoutActivityAttributes.ContentState.ActionButton]

    var body: some View {
        if !buttons.isEmpty {
            HStack(spacing: 8) {
                ForEach(buttons, id: \.id) { button in
                    Button(intent: WorkoutButtonIntent(action: button.id)) {
                        Text(button.label).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                }
            }
        }
    }
}
