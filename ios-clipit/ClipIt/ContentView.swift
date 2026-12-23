import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var engine: SyncEngine
    @State private var toast: String?
    @AppStorage(ClipboardSender.autoSendKey) private var autoSend = true

    @State private var tab = "clips"
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var columns: NavigationSplitViewVisibility = .all

    var body: some View {
        Group {
            if sizeClass == .regular {
                // iPad: a sidebar and a centred column, like the desktop app,
                // instead of a phone layout stretched across the screen.
                NavigationSplitView(columnVisibility: $columns) {
                    List(selection: Binding<String?>(get: { tab }, set: { if let t = $0 { tab = t } })) {
                        Label("Clips", systemImage: "doc.on.clipboard").tag("clips")
                        Label("Devices", systemImage: "laptopcomputer.and.iphone")
                            .badge(engine.pendingApprovals)
                            .tag("devices")
                    }
                    .scrollContentBackground(.hidden)
                    .background(Theme.card.opacity(0.5))
                    .navigationTitle("Clip It")
                } detail: {
                    if tab == "devices" { DevicesView(wide: true) } else { clipsTab }
                }
                .navigationSplitViewStyle(.balanced)
            } else {
                TabView(selection: $tab) {
                    clipsTab
                        .tabItem { Label("Clips", systemImage: "doc.on.clipboard") }
                        .tag("clips")
                    DevicesView()
                        .tabItem { Label("Devices", systemImage: "laptopcomputer.and.iphone") }
                        .badge(engine.pendingApprovals)
                        .tag("devices")
                }
            }
        }
        // A pairing request needs the user, so bring them to it.
        .onChange(of: engine.pendingApprovals) { count in
            if count > 0 { tab = "devices" }
        }
        .onChange(of: engine.notice) { notice in
            if let notice { show(notice.text) }
        }
        .overlay(alignment: .bottom) {
            if let toast {
                Text(toast)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.thinMaterial, in: Capsule())
                    .padding(.bottom, 64) // above the tab bar
                    .transition(.opacity)
            }
        }
        .tint(Theme.aqua)
        .preferredColorScheme(.dark)
    }

    // Composer and history search/filter state.
    @State private var draft = ""
    @State private var query = ""
    @State private var showFilter: String = "all"   // all, in, out
    @State private var deviceFilter: String = ""     // "" = any device
    @State private var newestFirst = true
    @FocusState private var composerFocused: Bool
    /// Clips are shown a page at a time; the next page loads when the last row appears.
    private static let page = 10
    @State private var shownCount = Self.page
    @State private var editingRetention = false

    private var filtering: Bool { showFilter != "all" || !deviceFilter.isEmpty || !newestFirst }

    private var clipDevices: [String] {
        Array(Set(engine.clips.flatMap { $0.device.components(separatedBy: ", ") })).sorted()
    }

    private var shownClips: [HistoryItem] {
        let q = query.trimmingCharacters(in: .whitespaces)
        let out = engine.clips.filter { h in
            (showFilter == "all" || h.direction == showFilter)
                && (deviceFilter.isEmpty || h.device.components(separatedBy: ", ").contains(deviceFilter))
                && (q.isEmpty || h.text.localizedCaseInsensitiveContains(q) || h.device.localizedCaseInsensitiveContains(q))
        }
        return newestFirst ? out : out.reversed()
    }

    private var clipsTab: some View {
        NavigationStack {
            List {
                Section {
                    composer
                } footer: {
                    Text("Type or paste anything, edit it, then tap the arrow to send it to your connected devices.")
                }
                .listRowBackground(Theme.card)

                Section {
                    let shown = shownClips
                    if engine.clips.isEmpty {
                        Text("Clips you send and receive show up here.").font(.footnote).foregroundStyle(.secondary)
                    } else if shown.isEmpty {
                        Text("No clips match.").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(shown.prefix(shownCount)) { ClipRow(item: $0) }
                    if shown.count > shownCount {
                        // Appears once scrolled to: then the next page is added.
                        ProgressView()
                            .frame(maxWidth: .infinity)
                            .onAppear { shownCount += Self.page }
                    }
                } header: {
                    HStack {
                        Text(query.isEmpty && !filtering ? "Recent" : "\(shownClips.count) of \(engine.clips.count) clips")
                        Spacer()
                        if !query.isEmpty || filtering {
                            Button("Clear") { query = ""; showFilter = "all"; deviceFilter = ""; newestFirst = true }
                                .font(.caption).textCase(nil)
                        }
                    }
                }
                .listRowBackground(Theme.card)

                Section {
                    Toggle("Send clipboard when Clip It opens", isOn: $autoSend)
                    if autoSend {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Skip the paste prompt").bold()
                            Text("In Settings → Clip It → Paste from Other Apps, choose Allow so iOS stops asking each time you open Clip It.")
                                .font(.footnote).foregroundStyle(.secondary)
                            Button("Open Settings") {
                                if let url = URL(string: UIApplication.openSettingsURLString) {
                                    UIApplication.shared.open(url)
                                }
                            }
                            .font(.footnote)
                        }
                        .padding(.vertical, 2)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Send in one tap").bold()
                        Text("Add \u{201C}Send Clipboard\u{201D} to the Action Button or Control Center (iOS 18+), or say \u{201C}Send clipboard with Clip It\u{201D} to Siri. In Shortcuts, Get Clipboard followed by Clip It's Send Text sends without opening the app.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 2)
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Send with Back Tap").bold()
                        Text("Double-tap the back of your iPhone to send what you copied, without opening Clip It.")
                            .font(.footnote).foregroundStyle(.secondary)
                        Text("1. In Shortcuts, make a shortcut with Get Clipboard, then Clip It's Send Text.\n2. In Settings → Accessibility → Touch → Back Tap → Double Tap, choose that shortcut.")
                            .font(.footnote).foregroundStyle(.secondary)
                        Button("Open Shortcuts") {
                            if let url = URL(string: "shortcuts://create-shortcut") {
                                UIApplication.shared.open(url)
                            }
                        }
                        .buttonStyle(.borderless)
                        .font(.footnote)
                    }
                    .padding(.vertical, 2)
                } header: { Text("Automatic sending") } footer: {
                    Text("After you leave Clip It, it keeps syncing for about 30 seconds, then pauses until you come back. iOS doesn't let apps stay connected longer.")
                }
                .listRowBackground(Theme.card)

                AnalyticsSection()
                    .listRowBackground(Theme.card)
            }
            .searchable(text: $query, prompt: "Search clips")
            .toolbar {
                ToolbarItemGroup(placement: .primaryAction) {
                    filterMenu
                    Button { editingRetention = true } label: {
                        Image(systemName: "clock.arrow.circlepath")
                    }
                    .accessibilityLabel("Auto-delete old clips")
                }
            }
            .sheet(isPresented: $editingRetention) {
                RetentionSheet(days: engine.retentionDays, onSave: { engine.setRetentionDays($0) }, onClear: { engine.clearHistory() })
            }
            // A new search, filter or sort starts again from the first page.
            .onChange(of: query) { _ in shownCount = Self.page }
            .onChange(of: showFilter) { _ in shownCount = Self.page }
            .onChange(of: deviceFilter) { _ in shownCount = Self.page }
            .onChange(of: newestFirst) { _ in shownCount = Self.page }
            .scrollContentBackground(.hidden)
            .scrollDismissesKeyboard(.interactively)
            .frame(maxWidth: 680)
            .frame(maxWidth: .infinity)
            .background(Theme.background)
            .navigationTitle("Clips")
        }
    }

    /// Paste (no "Allow Paste" prompt), edit, send.
    private var composer: some View {
        HStack(alignment: .bottom, spacing: 10) {
            PasteButton(payloadType: String.self) { strings in
                DispatchQueue.main.async { draft = strings.first ?? draft }
            }
            .labelStyle(.iconOnly)
            .buttonBorderShape(.capsule)
            TextField("Type or paste text to send", text: $draft, axis: .vertical)
                .lineLimit(1...6)
                .focused($composerFocused)
                .padding(.vertical, 8)
            Button {
                ClipboardSender.shared.sendTyped(draft)
                draft = ""
                composerFocused = false
            } label: {
                Image(systemName: "arrow.up.circle.fill").font(.system(size: 32))
            }
            .buttonStyle(.plain)
            .foregroundStyle(draft.isEmpty ? Color.gray : Theme.aqua)
            .disabled(draft.isEmpty)
            .accessibilityLabel("Send")
        }
    }

    /// Filters and sort live in one small menu: they're rarely needed.
    private var filterMenu: some View {
        Menu {
            Picker("Show", selection: $showFilter) {
                Text("All clips").tag("all")
                Text("Received").tag("in")
                Text("Sent").tag("out")
            }
            if !clipDevices.isEmpty {
                Picker("Device", selection: $deviceFilter) {
                    Text("Any device").tag("")
                    ForEach(clipDevices, id: \.self) { Text($0).tag($0) }
                }
                .pickerStyle(.menu)
            }
            Picker("Sort", selection: $newestFirst) {
                Text("Newest first").tag(true)
                Text("Oldest first").tag(false)
            }
        } label: {
            Image(systemName: filtering ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
        }
        .accessibilityLabel("Filter and sort")
    }

    private func show(_ message: String) {
        withAnimation { toast = message }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
            withAnimation { if toast == message { toast = nil } }
        }
    }
}

/// Sets how old clips get before they're deleted: 1 day by default, or any number of days.
struct RetentionSheet: View {
    let onSave: (Int) -> Void
    let onClear: () -> Void
    @State private var confirmingClear = false
    @State private var input: String
    @Environment(\.dismiss) private var dismiss

    init(days: Int, onSave: @escaping (Int) -> Void, onClear: @escaping () -> Void) {
        self.onSave = onSave
        self.onClear = onClear
        _input = State(initialValue: String(days))
    }

    private var parsed: Int? { Int(input.trimmingCharacters(in: .whitespaces)) }
    private var valid: Bool { parsed.map { (1...Retention.maxDays).contains($0) } ?? false }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        ForEach([1, 7, 30], id: \.self) { d in
                            Button(d == 1 ? "1 day" : "\(d) days") { input = String(d) }
                                .buttonStyle(.bordered)
                                .tint(parsed == d ? Theme.aqua : .gray)
                        }
                    }
                    HStack {
                        Text("Older than")
                        TextField("Days", text: $input)
                            .keyboardType(.numberPad)
                            .multilineTextAlignment(.trailing)
                            .onChange(of: input) { v in
                                let digits = String(v.filter(\.isNumber).prefix(4))
                                if digits != v { input = digits }
                            }
                        Text("days").foregroundStyle(.secondary)
                    }
                } header: {
                    Text("Delete clips older than")
                } footer: {
                    Text(valid ? "Clips older than this are deleted from this device." : "Enter 1 to \(Retention.maxDays) days.")
                }
                .listRowBackground(Theme.card)

                Section {
                    Button("Clear History", role: .destructive) { confirmingClear = true }
                        .confirmationDialog("Clear history?", isPresented: $confirmingClear, titleVisibility: .visible) {
                            Button("Clear History", role: .destructive) { onClear(); dismiss() }
                        } message: {
                            Text("All clips are deleted from this device. You can't undo this.")
                        }
                }
                .listRowBackground(Theme.card)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background)
            .navigationTitle("Delete old clips")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") { if let d = parsed { onSave(d) }; dismiss() }.disabled(!valid)
                }
            }
        }
        .presentationDetents([.medium])
        .preferredColorScheme(.dark)
        .tint(Theme.aqua)
    }
}
