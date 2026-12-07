import CryptoKit
import Foundation
import UIKit

struct TrustedPeer: Codable, Identifiable, Equatable {
    let id: String
    let name: String
    let platform: String
    let pub: String
}

/// This device's identity + paired devices, in UserDefaults.
final class Store {
    private let defaults = UserDefaults.standard
    let id: String
    let name: String
    let privateKey: P256.KeyAgreement.PrivateKey
    let publicB64: String

    init() {
        let defaults = UserDefaults.standard
        let loadedId: String
        let loadedKey: P256.KeyAgreement.PrivateKey
        if let savedId = defaults.string(forKey: "id"),
           let raw = defaults.data(forKey: "priv"),
           let key = try? P256.KeyAgreement.PrivateKey(rawRepresentation: raw) {
            loadedId = savedId
            loadedKey = key
        } else {
            loadedId = UUID().uuidString.lowercased() // protocol requires lowercase ids
            loadedKey = P256.KeyAgreement.PrivateKey()
            defaults.set(loadedId, forKey: "id")
            defaults.set(loadedKey.rawRepresentation, forKey: "priv")
        }
        id = loadedId
        privateKey = loadedKey
        publicB64 = Crypto.publicB64(loadedKey)
        name = UIDevice.current.name
    }

    var trusted: [TrustedPeer] {
        guard let data = defaults.data(forKey: "trusted"),
              let list = try? JSONDecoder().decode([TrustedPeer].self, from: data) else { return [] }
        return list
    }

    /// Trusted only if both the id and the public key match what we paired with.
    func isTrusted(id: String, pub: String) -> Bool {
        trusted.contains { $0.id == id && $0.pub == pub }
    }

    func addTrusted(_ peer: TrustedPeer) {
        save(trusted.filter { $0.id != peer.id } + [peer])
    }

    func removeTrusted(id: String) {
        save(trusted.filter { $0.id != id })
    }

    private func save(_ list: [TrustedPeer]) {
        defaults.set(try? JSONEncoder().encode(list), forKey: "trusted")
    }
}
