import SwiftUI
import UIKit

/// First tab: write or paste something to send, and the clips sent and received, by day.
struct ClipsView: View {
    @EnvironmentObject private var engine: SyncEngine
    let openSettings: () -> Void

    // Composer and history search/filter state.
    @State private var draft = ""
    @State private var query = ""
    @State private var showFilter: String = "all"   // all, in, out
    @State private var deviceFilter: String = ""     // "" = any device
    @State private var newestFirst = true
    @FocusState private var composerFocused: Bool
    @Environment(\.dynamicTypeSize) private var typeSize
    /// Clips are shown a page at a time; the next page loads when the last row appears.
    private static let page = 10
    @State private var shownCount = Self.page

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

    var body: some View {
        let shown = shownClips
        NavigationStack {
            List {
                Section { composer }
                    .listRowBackground(Theme.card)

                if !query.isEmpty || filtering {
                    Section {
                        HStack {
                            Text("\(shown.count) of \(engine.clips.count) clips").foregroundStyle(Theme.secondary)
                            Spacer()
                            Button("Clear") { query = ""; showFilter = "all"; deviceFilter = ""; newestFirst = true }
                                .buttonStyle(.borderless)
                        }
                        .font(.subheadline)
                    }
                    .listRowBackground(Color.clear)
                }

                if shown.isEmpty {
                    Text(engine.clips.isEmpty ? "Clips you send and receive show up here." : "No clips match.")
                        .font(.subheadline).foregroundStyle(Theme.secondary)
                        .listRowBackground(Color.clear)
                }
                ForEach(ClipDay.group(Array(shown.prefix(shownCount)))) { day in
                    Section {
                        ForEach(day.clips) { ClipRow(item: $0) }
                    } header: {
                        Text(day.title).textCase(nil)
                    }
                    .listRowBackground(Theme.card)
                }
                if shown.count > shownCount {
                    // Appears once scrolled to: then the next page is added.
                    ProgressView()
                        .frame(maxWidth: .infinity)
                        .listRowBackground(Color.clear)
                        .id(shownCount)
                        .onAppear { shownCount += Self.page }
                }
            }
            .searchable(text: $query, prompt: "Search clips")
            .toolbar {
                ToolbarItemGroup(placement: .primaryAction) {
                    filterMenu
                    SettingsButton(action: openSettings)
                }
            }
            // A new search, filter or sort starts again from the first page.
            .onChange(of: query) { _ in shownCount = Self.page }
            .onChange(of: showFilter) { _ in shownCount = Self.page }
            .onChange(of: deviceFilter) { _ in shownCount = Self.page }
            .onChange(of: newestFirst) { _ in shownCount = Self.page }
            .scrollDismissesKeyboard(.interactively)
            .screenBackground()
            .navigationTitle("Clips")
        }
    }

    /// One button at a time: Paste (no "Allow Paste" prompt) while the field is empty,
    /// then Send for what's in it.
    private var composer: some View {
        // The largest text sizes put the button under the field, so neither is cut off.
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .trailing, spacing: 10))
            : AnyLayout(HStackLayout(alignment: .bottom, spacing: 10))
        return layout {
            TextField(typeSize.isAccessibilitySize ? "Text to send" : "Type text to send", text: $draft, axis: .vertical)
                .lineLimit(1...6)
                .focused($composerFocused)
                .padding(.vertical, 8)
            if draft.isEmpty {
                PasteButton(payloadType: String.self) { strings in
                    DispatchQueue.main.async { draft = strings.first ?? draft }
                }
                .labelStyle(.titleOnly)
                .buttonBorderShape(.capsule)
                .tint(Theme.deepAccent)
            } else {
                Button("Send", action: send).primaryButton()
            }
        }
    }

    private func send() {
        let text = draft
        draft = ""
        composerFocused = false
        ClipboardSender.shared.sendTyped(text) { sent in
            // Nothing took it: put the text back, unless something new was typed meanwhile.
            if sent == 0, draft.isEmpty { draft = text }
        }
    }

    /// Filters and sort live in one small menu: they're rarely needed.
    private var filterMenu: some View {
        Menu {
            Picker("Show", selection: $showFilter) {
                Text("All Clips").tag("all")
                Text("Received").tag("in")
                Text("Sent").tag("out")
            }
            if !clipDevices.isEmpty {
                Picker("Device", selection: $deviceFilter) {
                    Text("Any Device").tag("")
                    ForEach(clipDevices, id: \.self) { Text($0).tag($0) }
                }
                .pickerStyle(.menu)
            }
            Picker("Sort", selection: $newestFirst) {
                Text("Newest First").tag(true)
                Text("Oldest First").tag(false)
            }
        } label: {
            Image(systemName: filtering ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
        }
        .accessibilityLabel("Filter and sort")
        .accessibilityValue(filtering ? "On" : "Off")
    }
}

/// Clips from the same day, under one heading.
struct ClipDay: Identifiable {
    let id: Date
    var clips: [HistoryItem]

    /// Keeps the order of `clips`, which is sorted by date either way.
    static func group(_ clips: [HistoryItem], calendar: Calendar = .current) -> [ClipDay] {
        var days: [ClipDay] = []
        for clip in clips {
            let day = calendar.startOfDay(for: clip.date)
            if days.last?.id == day {
                days[days.count - 1].clips.append(clip)
            } else {
                days.append(ClipDay(id: day, clips: [clip]))
            }
        }
        return days
    }

    var title: String {
        if Calendar.current.isDateInToday(id) { return "Today" }
        if Calendar.current.isDateInYesterday(id) { return "Yesterday" }
        return id.formatted(.dateTime.weekday(.wide).day().month(.wide))
    }
}

struct ClipRow: View {
    let item: HistoryItem
    @State private var expanded = false
    @Environment(\.dynamicTypeSize) private var typeSize

    private var isLong: Bool { item.text.count > 280 || item.text.filter { $0 == "\n" }.count >= 6 }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 0) {
                // The largest text sizes put the time on its own line.
                let layout = typeSize.isAccessibilitySize
                    ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
                    : AnyLayout(HStackLayout(spacing: 6))
                layout {
                    title.lineLimit(typeSize.isAccessibilitySize ? 3 : 1)
                    Spacer(minLength: 0)
                    Text(item.date.formatted(date: .omitted, time: .shortened))
                        .foregroundStyle(Theme.secondary).monospacedDigit()
                }
                // Keeps the buttons at the trailing edge when the time is on its own line.
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .ignore)
                // Without the arrow, which VoiceOver would read as "Up" or "Down".
                .accessibilityLabel("\(item.direction == "in" ? "From" : "To") \(item.device), \(item.date.formatted(date: .omitted, time: .shortened))")
                Group {
                    Button { ClipboardSender.shared.copyLocally(item.text) } label: { target("doc.on.doc") }
                        .accessibilityLabel("Copy")
                    Menu {
                        Button { ClipboardSender.shared.sendTyped(item.text) } label: { Label("Send Again", systemImage: "paperplane") }
                        ShareLink(item: item.text)
                        Button(role: .destructive) { SyncEngine.shared.deleteClip(item.id) } label: { Label("Delete", systemImage: "trash") }
                            .tint(.red) // the app's tint would color the icon
                    } label: { target("ellipsis") }
                        .accessibilityLabel("More")
                }
                .buttonStyle(.borderless)
                // 44 pt targets without making the row taller.
                .padding(.vertical, -12)
            }
            .padding(.trailing, -12)
            .font(.footnote)
            // Drag to select any part of the text.
            SelectableText(text: item.text, maxLines: expanded ? 0 : 6)
            if isLong {
                Button(expanded ? "Show Less" : "Show More") { withAnimation { expanded.toggle() } }
                    .font(.footnote)
                    .buttonStyle(.borderless)
            }
        }
        .padding(.vertical, 4)
        .swipeActions {
            Button("Delete", role: .destructive) { SyncEngine.shared.deleteClip(item.id) }
        }
    }

    private var title: Text {
        let incoming = item.direction == "in"
        return Text(Image(systemName: incoming ? "arrow.down" : "arrow.up")).foregroundColor(Theme.secondary)
            + Text(incoming ? " From " : " To ").foregroundColor(Theme.secondary)
            + Text(item.device).bold()
    }

    private func target(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
    }
}

/// Read-only text that supports partial selection (SwiftUI's Text only copies the whole string).
struct SelectableText: UIViewRepresentable {
    let text: String
    var maxLines = 0
    /// Re-measures the text when the person changes the system text size.
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    func makeUIView(context: Context) -> UITextView {
        let v = UITextView()
        v.isEditable = false
        v.isSelectable = true
        v.isScrollEnabled = false
        v.backgroundColor = .clear
        v.textContainerInset = .zero
        v.textContainer.lineFragmentPadding = 0
        v.font = UIFontMetrics(forTextStyle: .footnote)
            .scaledFont(for: .monospacedSystemFont(ofSize: 13, weight: .regular))
        v.adjustsFontForContentSizeCategory = true
        v.textColor = .label
        v.dataDetectorTypes = [.link]
        v.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        return v
    }

    func updateUIView(_ v: UITextView, context: Context) {
        if v.text != text { v.text = text }
        v.textContainer.maximumNumberOfLines = maxLines
        v.textContainer.lineBreakMode = maxLines > 0 ? .byTruncatingTail : .byWordWrapping
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: UITextView, context: Context) -> CGSize? {
        let width = proposal.width ?? 320
        let size = uiView.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude))
        return CGSize(width: width, height: ceil(size.height))
    }
}
