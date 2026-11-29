import AppIntents
import SwiftUI
import UserNotifications

struct Preferences: View {
    @AppStorage("wifi") var wifi = false
    @AppStorage("notify") var notify = false
    @AppStorage("theme") var theme = "system"
    @AppStorage("language") var language = "system"
    @AppStorage("slots") var slots = 1
    @AppStorage("bitrate") var rate = 0
    @AppStorage("live") var live = true
    @AppStorage("bookmarks") var bookmarks = false
    @State private var denied = false
    var body: some View {
        Form {
            Section("Downloads") {
                FormatPicker(rate:$rate)
                Stepper(value:$slots,in:1...4) { HStack { Text("Concurrent downloads"); Spacer(); Text(slots,format:.number) } }
                    .onChange(of:slots) { _, _ in Transfers.shared.schedule() }
                Toggle("Wi-Fi only for new downloads",isOn:$wifi)
                Toggle("Live Activities",isOn:$live)
                Toggle("Completion notifications",isOn:$notify).onChange(of:notify) { _, value in
                    if value { Task {
                        let allowed = (try? await UNUserNotificationCenter.current().requestAuthorization(options:[.alert,.sound])) == true
                        if !allowed { notify = false; denied = true }
                    } }
                }
                Toggle("Remember playback position",isOn:$bookmarks)
            }
            Section("Quick Download") {
                Text("Create a shortcut with the Review copied link action. In Settings → Accessibility → Touch → Back Tap, assign that shortcut to Double Tap.")
                ShortcutsLink()
            }
            Section("Appearance") {
                Picker("Theme",selection:$theme) { Text("System").tag("system"); Text("Light").tag("light"); Text("Dark").tag("dark") }
                Picker("Language",selection:$language) { Text("System").tag("system"); Text(verbatim:"العربية").tag("ar"); Text(verbatim:"English").tag("en") }
            }
            Section("Files") { Text("Find your files in Files → On My iPhone or iPad → dosos73. Use Share to save a copy elsewhere.") }
            Section("About") {
                Link("dosos73",destination:URL(string:"https://taroq4-2.github.io/dosos73/")!)
                Link("Source and licenses",destination:URL(string:"https://github.com/taroq4-2/dosos73/tree/feature/apple-testflight/apple")!)
                Text("MP3 encoding uses LAME 3.100 (LGPL).")
            }
        }.alert("Notifications are disabled in Settings.",isPresented:$denied) { Button("OK") {} }
    }
}

