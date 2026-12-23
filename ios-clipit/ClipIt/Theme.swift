import SwiftUI
import UIKit

/// Follows the system's light or dark setting, with the same palette as the desktop app.
/// Aqua is the brand color; on white it has only 1.5:1 contrast, so light mode uses a
/// deeper teal of the same hue (AccentColor in the asset catalog holds the same pair).
enum Theme {
    static let accent = adaptive(light: 0x007A85, dark: 0x2EE6F0)
    /// Text on top of `accent`.
    static let onAccent = adaptive(light: 0xFFFFFF, dark: 0x00191B)
    /// For controls that always draw white on the tint (PasteButton's text, a switch's knob):
    /// the deeper teal in dark mode too.
    static let deepAccent = adaptive(light: 0x007A85, dark: 0x007A85)
    static let background = adaptive(light: 0xF2F3F5, dark: 0x15191B)
    static let card = adaptive(light: 0xFFFFFF, dark: 0x1F2527)
    static let secondary = adaptive(light: 0x56666A, dark: 0x9FB0B5)
    static let ok = adaptive(light: 0x1A7F37, dark: 0x4ADE80)
    static let warn = adaptive(light: 0x8A5A00, dark: 0xF0B455)
    static let danger = adaptive(light: 0xC4302B, dark: 0xFF7B7B)

    private static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { $0.userInterfaceStyle == .dark ? UIColor(rgb: dark) : UIColor(rgb: light) })
    }
}

private extension UIColor {
    convenience init(rgb: UInt32) {
        self.init(red: CGFloat((rgb >> 16) & 0xFF) / 255,
                  green: CGFloat((rgb >> 8) & 0xFF) / 255,
                  blue: CGFloat(rgb & 0xFF) / 255, alpha: 1)
    }
}

extension View {
    /// The filled accent button, for the one main action in a row or sheet.
    func primaryButton() -> some View {
        buttonStyle(.borderedProminent)
            .buttonBorderShape(.capsule)
            .tint(Theme.accent)
            .foregroundStyle(Theme.onAccent)
    }

    /// Lists sit in a centred column, so lines stay readable on iPad.
    func screenBackground() -> some View {
        scrollContentBackground(.hidden)
            .frame(maxWidth: 680)
            .frame(maxWidth: .infinity)
            .background(Theme.background)
    }
}
