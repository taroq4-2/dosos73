import ActivityKit
import SwiftUI
import WidgetKit

private struct Meter: View {
    let state: TransferActivity.ContentState
    var body: some View {
        if let value = state.fraction {
            Text(value, format: .percent.precision(.fractionLength(0))).monospacedDigit()
        } else {
            Text(ByteCountFormatter.string(fromByteCount: state.received, countStyle: .file)).monospacedDigit()
        }
    }
}

struct TransferLive: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: TransferActivity.self) { context in
            VStack(alignment: .leading, spacing: 8) {
                Label(context.attributes.filename, systemImage: "arrow.down.circle.fill").lineLimit(1)
                ProgressView(value: context.state.fraction)
                HStack { Text(LocalizedStringKey(context.state.status)); Spacer(); Meter(state: context.state) }
                    .font(.caption)
            }.padding().tint(.cyan).activityBackgroundTint(.black).foregroundStyle(.white)
            .widgetURL(URL(string: "dosos73://queue"))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) { Image(systemName: "arrow.down.circle.fill").foregroundStyle(.cyan) }
                DynamicIslandExpandedRegion(.trailing) { Meter(state: context.state) }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading) { Text(context.attributes.filename).lineLimit(1); ProgressView(value: context.state.fraction).tint(.cyan) }
                }
            } compactLeading: { Image(systemName: "arrow.down").foregroundStyle(.cyan) }
            compactTrailing: { Meter(state: context.state).font(.caption2) }
            minimal: { Image(systemName: "arrow.down.circle").foregroundStyle(.cyan) }
            .widgetURL(URL(string: "dosos73://queue")).keylineTint(.cyan)
        }
    }
}

struct Entry: TimelineEntry { let date: Date }
struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> Entry { Entry(date: .now) }
    func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) { completion(Entry(date: .now)) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
        completion(Timeline(entries: [Entry(date: .now)], policy: .never))
    }
}
struct QuickWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "QuickDownload", provider: Provider()) { _ in
            VStack(alignment: .leading) {
                Image(systemName: "link.badge.plus").font(.largeTitle).foregroundStyle(.cyan)
                Spacer()
                Text("dosos73").bold()
                Text("Review copied link").font(.caption)
            }.frame(maxWidth: .infinity, alignment: .leading)
            .containerBackground(.regularMaterial, for: .widget)
            .widgetURL(URL(string: "dosos73://paste"))
        }.configurationDisplayName("Review copied link").supportedFamilies([.systemSmall])
    }
}
@main struct Widgets: WidgetBundle {
    var body: some Widget { QuickWidget(); TransferLive() }
}

