import AppIntents
import SwiftUI
import WidgetKit

@main
struct ClipItControlsBundle: WidgetBundle {
    var body: some Widget {
        SendClipboardControl()
    }
}

/// Control Center / Lock Screen / Action Button control (iOS 18+). Runs
/// SendClipboardIntent, which opens Clip It and sends the clipboard.
struct SendClipboardControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "co.quantyr.clipit.send-clipboard") {
            ControlWidgetButton(action: SendClipboardIntent()) {
                Label("Send Clipboard", systemImage: "doc.on.clipboard")
            }
        }
        .displayName("Send Clipboard")
        .description("Sends your clipboard to your paired devices.")
    }
}
