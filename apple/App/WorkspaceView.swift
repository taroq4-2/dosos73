import SwiftUI
import AppIntents
import AVKit
import QuickLook
import UserNotifications

struct WorkspaceView: View {
    @EnvironmentObject var router: Router
    @EnvironmentObject var transfers: Transfers
    @Environment(\.scenePhase) var scene
    @Environment(\.horizontalSizeClass) var width
    @State private var address = ""
    @State private var review: LinkReview?
    @State private var message: LocalizedStringKey?
    @State private var selection: Job?
    @State private var preview: URL?
    @State private var query = ""
    @AppStorage("filter") private var filter = "all"
    @AppStorage("bitrate") private var defaultRate = 0
    let accent = Color(red: 0.07, green: 0.48, blue: 0.84)
    private let symbols = ["arrow.down.left.circle", "arrow.down.to.line", "folder", "slider.horizontal.3"]
    private let titles = ["Home", "Transfers", "Library", "Settings"]
    var body: some View {
        Group {
            if width == .regular {
                NavigationSplitView {
                    List { ForEach(0..<4, id: \.self) { i in
                        Button { router.tab = i } label: { Label(LocalizedStringKey(titles[i]), systemImage: symbols[i]) }
                            .listRowBackground(router.tab == i ? accent.opacity(0.12) : Color.clear)
                    } }.navigationTitle("dosos73")
                } detail: { pane(router.tab) }
            } else {
                TabView(selection: $router.tab) {
                    ForEach(0..<4, id: \.self) { i in
                        pane(i).tabItem { Label(LocalizedStringKey(titles[i]), systemImage: symbols[i]) }.tag(i)
                    }
                }
            }
        }.tint(accent)
        .sheet(item: $review) { item in
            ReviewSheet(urls: item.urls, initialRate: defaultRate) { rate, urls in
                for url in urls { transfers.enqueue(url, bitrate: rate) }
                address = ""; review = nil; router.tab = 1
            }.presentationDetents([.medium, .large])
        }
        .sheet(item: $selection) { job in PlayerSheet(job: job) }
        .quickLookPreview($preview)
        .alert("Review link", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
            Button("OK") { message = nil }
        } message: { if let message { Text(message) } }
        .onChange(of: router.pasteRequest, initial: true) { _, _ in handlePaste() }
        .onChange(of: scene) { _, _ in handlePaste() }
    }
    private func handlePaste() {
        guard router.pasteRequest, scene == .active else { return }
        router.pasteRequest = false
        address = UIPasteboard.general.string ?? ""
        analyze()
    }
    private func analyze() {
        let lines = address.split(whereSeparator: \.isNewline)
        let urls = lines.compactMap { Input.url(String($0)) }
        guard !urls.isEmpty, urls.count == lines.count else { message = "Enter a valid HTTPS link."; return }
        review = LinkReview(urls: urls)
    }
    private func open(_ job: Job) {
        let ext = job.file.pathExtension.lowercased()
        if ["mp3","m4a","mp4","mov","wav","aac","m4v","aiff"].contains(ext) { selection = job }
        else { preview = job.file }
    }
    @ViewBuilder private func pane(_ i: Int) -> some View {
        NavigationStack {
            switch i {
            case 0:
                ScrollView {
                    VStack(alignment: .leading, spacing: 24) {
                        HStack {
                            Image("Identity").resizable().frame(width: 45,height: 45).clipShape(RoundedRectangle(cornerRadius: 12))
                            Text("dosos73").font(.system(.title2, design: .rounded, weight: .bold))
                            Spacer()
                            Button { router.tab = 3 } label: { Image(systemName:"slider.horizontal.3").padding(10) }.accessibilityLabel("Settings")
                        }
                        VStack(alignment: .leading, spacing: 17) {
                            Image(systemName: "arrow.down.to.line.circle.fill").font(.title).foregroundStyle(.cyan)
                            Text("New download").font(.largeTitle.bold())
                            HStack {
                                TextField("Paste HTTPS link", text: $address, axis: .vertical)
                                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                                    .accessibilityIdentifier("address")
                                PasteButton(payloadType: String.self) { strings in address = strings.joined(separator: "\n") }
                                    .labelStyle(.iconOnly)
                            }.padding(12).background(.white.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
                            Button(action: analyze) {
                                Label("Review link", systemImage: "arrow.right.circle.fill").frame(maxWidth: .infinity)
                            }.buttonStyle(.borderedProminent).tint(.white).foregroundStyle(.black)
                        }.padding(22).frame(maxWidth: .infinity, alignment: .leading)
                        .foregroundStyle(.white).environment(\.colorScheme, .dark)
                        .background(LinearGradient(colors: [Color(red:0.04,green:0.12,blue:0.21), Color(red:0.07,green:0.22,blue:0.32)], startPoint:.topLeading,endPoint:.bottomTrailing), in: RoundedRectangle(cornerRadius: 25))
                        HStack(spacing: 12) {
                            tile("Transfers", "arrow.down.circle", transfers.jobs.filter { $0.phase != .finished }.count, 1)
                            tile("Library", "folder.fill", transfers.jobs.filter { $0.phase == .finished }.count, 2)
                        }
                        Text("Recent files").font(.title2.bold())
                        let recent = Array(transfers.jobs.reversed().filter { $0.phase == .finished }.prefix(3))
                        if recent.isEmpty { Label("Completed files appear here.", systemImage: "tray").foregroundStyle(.secondary) }
                        ForEach(recent) { j in Button { open(j) } label: { Label(j.name, systemImage: "doc").lineLimit(1) } }
                    }.padding(20).frame(maxWidth: 640)
                }.frame(maxWidth: .infinity)
            case 1:
                List {
                    ForEach(transfers.jobs) { job in
                        VStack(alignment: .leading, spacing: 8) {
                            Text(job.name).font(.headline).lineLimit(2)
                            if job.phase == .downloading { ProgressView(value: job.fraction) }
                            HStack {
                                Text(LocalizedStringKey(job.phase.rawValue)).foregroundStyle(.secondary)
                                Spacer()
                                Text(ByteCountFormatter.string(fromByteCount: job.received, countStyle: .file)).monospacedDigit()
                                if [.downloading,.paused,.waiting,.failed].contains(job.phase) {
                                    Button { transfers.toggle(job) } label: {
                                        Image(systemName: [.downloading,.waiting].contains(job.phase) ? "pause.circle" : "play.circle")
                                    }.buttonStyle(.borderless).accessibilityLabel([.downloading,.waiting].contains(job.phase) ? Text("Pause") : Text("Resume"))
                                }
                            }.font(.subheadline)
                            if let reason = job.error { Text(reason).font(.caption).foregroundStyle(.red) }
                        }.padding(.vertical,4).swipeActions {
                            if job.phase != .converting { Button("Delete",role:.destructive) { transfers.remove(job) } }
                        }
                    }.onMove(perform: transfers.move)
                }.overlay { if transfers.jobs.isEmpty { ContentUnavailableView("No transfers", systemImage:"arrow.down.circle") } }
                .navigationTitle("Transfers").toolbar { EditButton() }
            case 2:
                List {
                    Picker("Filter", selection: $filter) {
                        Text("All").tag("all"); Text("Audio").tag("audio"); Text("Video").tag("video")
                    }.pickerStyle(.segmented)
                    ForEach(transfers.jobs.reversed().filter(matches)) { job in
                        HStack {
                            Button { open(job) } label: { Label(job.name,systemImage:"doc.richtext").lineLimit(2) }
                            Spacer(); ShareLink(item: job.file) { Image(systemName:"square.and.arrow.up") }.buttonStyle(.borderless)
                        }.swipeActions { Button("Delete",role:.destructive) { transfers.remove(job) } }
                    }
                    if !transfers.jobs.contains(where: matches) { ContentUnavailableView("No matching files",systemImage:"folder") }
                }.navigationTitle("Library").searchable(text:$query)
            default: Preferences().navigationTitle("Settings")
            }
        }
    }
    private func matches(_ j: Job) -> Bool {
        guard j.phase == .finished && (query.isEmpty || j.name.localizedCaseInsensitiveContains(query)) else { return false }
        let ext = j.file.pathExtension.lowercased()
        return filter == "all" || (filter == "audio" ? ["mp3","m4a","aac","aiff","wav"] : ["mp4","mov","m4v","webm"]).contains(ext)
    }
    private func tile(_ label: LocalizedStringKey,_ symbol: String,_ count: Int,_ tab: Int) -> some View {
        Button { router.tab = tab } label: {
            VStack(alignment:.leading,spacing:12) {
                HStack { Image(systemName:symbol); Spacer(); Text(count,format:.number).monospacedDigit() }
                Text(label).font(.headline)
            }.padding().frame(maxWidth:.infinity,alignment:.leading).background(Color(uiColor:.secondarySystemGroupedBackground),in:RoundedRectangle(cornerRadius:17))
        }.foregroundStyle(.primary)
    }
}
struct LinkReview: Identifiable { let id = UUID(); let urls: [URL] }
struct ReviewSheet: View {
    let urls: [URL]
    @State private var rate: Int
    @State private var choices: [URL] = []
    @State private var chosen: URL?
    @State private var loading = true
    @State private var sourceError: String?
    let start: (Int, [URL]) -> Void
    init(urls: [URL], initialRate: Int, start: @escaping (Int, [URL]) -> Void) {
        self.urls = urls; _rate = State(initialValue: initialRate); self.start = start
    }
    var body: some View {
        NavigationStack { Form {
            Section("Source") { ForEach(Array(urls.enumerated()), id: \.offset) { _, url in
                VStack(alignment:.leading) { Text(Input.filename(url.lastPathComponent)); Text(url.host ?? "").font(.caption).foregroundStyle(.secondary) }
            } }
            if !choices.isEmpty { Picker("File",selection:$chosen) { ForEach(choices,id:\.self) { url in Text(Input.filename(url.lastPathComponent)).tag(Optional(url)) } } }
            Section("Save as") { FormatPicker(rate:$rate) }
            if let sourceError { Text(sourceError).foregroundStyle(.red) }
            Button { start(rate, chosen.map { [$0] } ?? urls) } label: { Label("Start download",systemImage:"arrow.down.to.line").frame(maxWidth:.infinity) }.disabled(loading || sourceError != nil)
        }.navigationTitle("Review link").task {
            defer { loading = false }
            guard urls.count == 1, let url = urls.first else { return }
            do {
                let options = try await Sources.choices(url)
                guard let first = options.first else { throw URLError(.resourceUnavailable) }
                if options != [url] { choices = options; chosen = first }
            } catch { sourceError = error.localizedDescription }
        } }
    }
}
struct FormatPicker: View {
    @Binding var rate: Int
    var body: some View {
        Picker("Format", selection:$rate) {
            Text("Original quality").tag(0)
            Text(verbatim:"MP4 · 720p").tag(-720)
            Text(verbatim:"MP4 · 1080p").tag(-1080)
            ForEach([128,192,256,320],id:\.self) { n in Text(verbatim:"MP3 · \(n) kbps").tag(n) }
        }
    }
}

