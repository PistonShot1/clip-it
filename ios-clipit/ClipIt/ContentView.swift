import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var engine: SyncEngine
    @State private var toast: String?
    @State private var tab: AppTab = .clips
    @State private var sheet: AppSheet?
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var columns: NavigationSplitViewVisibility = .all

    var body: some View {
        Group {
            if sizeClass == .regular {
                // iPad: a sidebar and a centred column, like the desktop app,
                // instead of a phone layout stretched across the screen.
                NavigationSplitView(columnVisibility: $columns) {
                    List(selection: Binding<AppTab?>(get: { tab }, set: { if let t = $0 { tab = t } })) {
                        ForEach(AppTab.allCases) { t in
                            Label(t.title, systemImage: t.symbol)
                                .foregroundStyle(tab == t ? Theme.accent : Color.primary)
                                .badge(t == .devices ? engine.pendingApprovals : 0)
                                .tag(t)
                                .listRowBackground(
                                    RoundedRectangle(cornerRadius: 10)
                                        .fill(tab == t ? Theme.accent.opacity(0.15) : Color.clear)
                                )
                        }
                    }
                    // Larger text would split "Devices" over two lines in this narrow column.
                    .dynamicTypeSize(...DynamicTypeSize.accessibility2)
                    .navigationTitle("Clipward")
                } detail: {
                    screen(tab)
                }
                .navigationSplitViewStyle(.balanced)
            } else {
                TabView(selection: $tab) {
                    ForEach(AppTab.allCases) { t in
                        screen(t)
                            .tabItem { Label(t.title, systemImage: t.symbol) }
                            .badge(t == .devices ? engine.pendingApprovals : 0)
                            .tag(t)
                    }
                }
            }
        }
        .sheet(item: $sheet) { which in
            switch which {
            case .settings: SettingsView()
            case .pairing(let id): PairingSheet(connection: id)
            }
        }
        // A pairing request needs the person, so show the code wherever they are.
        .onChange(of: engine.approvalIDs) { ids in
            if case .pairing(let id) = sheet, ids.contains(id) { return }
            if let next = ids.first {
                tab = .devices
                sheet = .pairing(next)
            } else if case .pairing = sheet {
                sheet = nil
            }
        }
        .onChange(of: engine.notice) { notice in
            if let notice { show(notice.text) }
        }
        .overlay(alignment: .bottom) {
            if let toast {
                Text(toast)
                    .font(.subheadline)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .padding(.horizontal, 16)
                    .padding(.bottom, 72) // above the tab bar
                    .transition(.opacity)
                    .accessibilityHidden(true) // announced instead
            }
        }
        .tint(Theme.accent)
    }

    @ViewBuilder
    private func screen(_ t: AppTab) -> some View {
        switch t {
        case .clips: ClipsView(openSettings: { sheet = .settings })
        case .devices: DevicesView(openSettings: { sheet = .settings }, openPairing: { sheet = .pairing($0) })
        }
    }

    private func show(_ message: String) {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        UIAccessibility.post(notification: .announcement, argument: message)
        withAnimation { toast = message }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
            withAnimation { if toast == message { toast = nil } }
        }
    }
}

enum AppTab: String, CaseIterable, Identifiable {
    case clips, devices

    var id: Self { self }
    var title: String { self == .clips ? "Clips" : "Devices" }
    var symbol: String { self == .clips ? "doc.on.clipboard" : "laptopcomputer.and.iphone" }
}

/// One sheet at a time: a pairing request replaces Settings if it's open.
enum AppSheet: Identifiable {
    case settings
    case pairing(UUID)

    var id: String {
        switch self {
        case .settings: return "settings"
        case .pairing(let id): return id.uuidString
        }
    }
}

struct SettingsButton: View {
    let action: () -> Void

    var body: some View {
        Button(action: action) { Image(systemName: "gearshape") }
            .accessibilityLabel("Settings")
    }
}
