import Foundation

enum ClipItConfig {
    static let port: UInt16 = 47823
    static let serviceType = "_clipit._tcp"
    static let platform = "ios"
    static let protocolVersion = 1
}

/// Wire messages (see PROTOCOL.md). Sent as WebSocket text frames.
enum Msg: Equatable {
    case hello(id: String, name: String, platform: String, pub: String)
    case pairAccept
    case pairReject
    case clip(nonce: String, ct: String)

    func json() -> Data {
        let obj: [String: Any]
        switch self {
        case let .hello(id, name, platform, pub):
            obj = ["type": "hello", "v": ClipItConfig.protocolVersion, "id": id, "name": name, "platform": platform, "pub": pub]
        case .pairAccept:
            obj = ["type": "pair_accept"]
        case .pairReject:
            obj = ["type": "pair_reject"]
        case let .clip(nonce, ct):
            obj = ["type": "clip", "nonce": nonce, "ct": ct]
        }
        return (try? JSONSerialization.data(withJSONObject: obj)) ?? Data()
    }

    static func parse(_ data: Data) -> Msg? {
        guard let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = o["type"] as? String else { return nil }
        switch type {
        case "hello":
            guard let id = o["id"] as? String, let pub = o["pub"] as? String else { return nil }
            return .hello(id: id, name: o["name"] as? String ?? "Unknown", platform: o["platform"] as? String ?? "?", pub: pub)
        case "pair_accept": return .pairAccept
        case "pair_reject": return .pairReject
        case "clip":
            guard let n = o["nonce"] as? String, let ct = o["ct"] as? String else { return nil }
            return .clip(nonce: n, ct: ct)
        default: return nil
        }
    }
}

struct ClipPayload: Codable {
    let id: String
    let text: String
    let ts: Int64
}
