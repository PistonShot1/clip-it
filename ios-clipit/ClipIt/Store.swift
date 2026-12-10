import CryptoKit
import Foundation
import Security
import UIKit

struct TrustedPeer: Codable, Identifiable, Equatable {
    let id: String
    let name: String
    let platform: String
    let pub: String
}

/// This device's identity + paired devices. The id and paired devices live in
/// UserDefaults; the private key lives in the Keychain (this device only, never
/// synced to iCloud or included in backups restored to another phone).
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
        if let savedId = defaults.string(forKey: "id"), let key = Self.loadKey(defaults: defaults) {
            loadedId = savedId
            loadedKey = key
        } else {
            loadedId = UUID().uuidString.lowercased() // protocol requires lowercase ids
            loadedKey = P256.KeyAgreement.PrivateKey()
            defaults.set(loadedId, forKey: "id")
            defaults.removeObject(forKey: "trusted") // pairings were made with the old key
            Self.saveKey(loadedKey, defaults: defaults)
        }
        id = loadedId
        privateKey = loadedKey
        publicB64 = Crypto.publicB64(loadedKey)
        name = UIDevice.current.name
    }

    // MARK: - Private key in the Keychain

    /// Keychain first; otherwise migrate the plaintext key older versions kept in UserDefaults.
    private static func loadKey(defaults: UserDefaults) -> P256.KeyAgreement.PrivateKey? {
        if let raw = Keychain.read(), let key = try? P256.KeyAgreement.PrivateKey(rawRepresentation: raw) {
            defaults.removeObject(forKey: "priv") // leftover from an interrupted migration
            return key
        }
        guard let raw = defaults.data(forKey: "priv"),
              let key = try? P256.KeyAgreement.PrivateKey(rawRepresentation: raw) else { return nil }
        saveKey(key, defaults: defaults)
        return key
    }

    /// Saves to the Keychain and removes any plaintext copy. If the Keychain write
    /// fails, keeps the key in UserDefaults so the app keeps working, and retries
    /// the migration on next launch.
    private static func saveKey(_ key: P256.KeyAgreement.PrivateKey, defaults: UserDefaults) {
        if Keychain.write(key.rawRepresentation) {
            defaults.removeObject(forKey: "priv")
        } else {
            defaults.set(key.rawRepresentation, forKey: "priv")
        }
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

/// Minimal Keychain wrapper for the one secret this app has.
private enum Keychain {
    private static let service = "co.quantyr.clipit"
    private static let account = "identity-p256"

    private static var baseQuery: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: account]
    }

    static func read() -> Data? {
        var query = baseQuery
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &out) == errSecSuccess else { return nil }
        return out as? Data
    }

    static func write(_ data: Data) -> Bool {
        SecItemDelete(baseQuery as CFDictionary)
        var item = baseQuery
        item[kSecValueData as String] = data
        // Readable after the first unlock, so syncing can resume without the user
        // unlocking again; never leaves this device.
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess
    }
}
