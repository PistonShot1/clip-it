import CryptoKit
import Foundation
import Security
import UIKit
import SQLite3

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

    // MARK: - Disconnected devices and connection log

    /// Known devices the user disconnected: not dialed, and turned away if they dial us.
    var paused: Set<String> {
        Set(defaults.stringArray(forKey: "paused") ?? [])
    }

    func setPaused(_ id: String, _ value: Bool) {
        var set = paused
        if value { set.insert(id) } else { set.remove(id) }
        defaults.set(Array(set), forKey: "paused")
    }

    /// Connection log entries from the last day, newest first.
    func events(now: Date = Date()) -> [HistoryItem] {
        guard let data = defaults.data(forKey: "events"),
              let list = try? JSONDecoder().decode([StoredEvent].self, from: data) else { return [] }
        return list
            .filter { now.timeIntervalSince($0.date) < Store.eventTTL }
            .map { HistoryItem(direction: "info", text: $0.text, device: $0.device, date: $0.date) }
    }

    func saveEvents(_ list: [HistoryItem]) {
        let stored = list.map { StoredEvent(text: $0.text, device: $0.device, date: $0.date) }
        defaults.set(try? JSONEncoder().encode(stored), forKey: "events")
    }

    /// Clips older than this many days are deleted.
    var retentionDays: Int {
        get { Retention.clamp(defaults.object(forKey: Retention.key) as? Int ?? Retention.defaultDays) }
        set { defaults.set(Retention.clamp(newValue), forKey: Retention.key) }
    }

    /// Connection log entries expire after a day.
    static let eventTTL: TimeInterval = 24 * 60 * 60

    private struct StoredEvent: Codable {
        let text: String
        let device: String
        let date: Date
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

/// Clip history (sent and received) in the system SQLite, in Application Support.
final class ClipDB {
    static let maxClips = 1000
    private var db: OpaquePointer?
    private static let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self) // SQLITE_TRANSIENT

    init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let path = dir.appendingPathComponent("clips.sqlite").path
        guard sqlite3_open(path, &db) == SQLITE_OK else { db = nil; return }
        exec("PRAGMA secure_delete = ON") // overwrite deleted clips on disk: they can be passwords
        exec("""
            CREATE TABLE IF NOT EXISTS clips (
                id TEXT PRIMARY KEY,
                direction TEXT NOT NULL,
                text TEXT NOT NULL,
                device TEXT NOT NULL,
                ts REAL NOT NULL
            );
            CREATE INDEX IF NOT EXISTS clips_ts ON clips(ts);
            """)
    }

    deinit { sqlite3_close(db) }

    /// Newest first.
    func all() -> [HistoryItem] {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, "SELECT id, direction, text, device, ts FROM clips ORDER BY ts DESC LIMIT \(Self.maxClips)", -1, &stmt, nil) == SQLITE_OK else { return [] }
        defer { sqlite3_finalize(stmt) }
        var out: [HistoryItem] = []
        while sqlite3_step(stmt) == SQLITE_ROW {
            let col = { (i: Int32) in String(cString: sqlite3_column_text(stmt, i)) }
            out.append(HistoryItem(
                id: UUID(uuidString: col(0)) ?? UUID(),
                direction: col(1), text: col(2), device: col(3),
                date: Date(timeIntervalSince1970: sqlite3_column_double(stmt, 4))
            ))
        }
        return out
    }

    func insert(_ item: HistoryItem) {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO clips (id, direction, text, device, ts) VALUES (?, ?, ?, ?, ?)", -1, &stmt, nil) == SQLITE_OK else { return }
        defer { sqlite3_finalize(stmt) }
        sqlite3_bind_text(stmt, 1, item.id.uuidString, -1, Self.transient)
        sqlite3_bind_text(stmt, 2, item.direction, -1, Self.transient)
        sqlite3_bind_text(stmt, 3, item.text, -1, Self.transient)
        sqlite3_bind_text(stmt, 4, item.device, -1, Self.transient)
        sqlite3_bind_double(stmt, 5, item.date.timeIntervalSince1970)
        sqlite3_step(stmt)
        // Keep the newest maxClips.
        exec("DELETE FROM clips WHERE id NOT IN (SELECT id FROM clips ORDER BY ts DESC LIMIT \(Self.maxClips))")
    }

    func delete(id: UUID) {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, "DELETE FROM clips WHERE id = ?", -1, &stmt, nil) == SQLITE_OK else { return }
        defer { sqlite3_finalize(stmt) }
        sqlite3_bind_text(stmt, 1, id.uuidString, -1, Self.transient)
        sqlite3_step(stmt)
    }

    func deleteAll() {
        exec("DELETE FROM clips")
    }

    /// Deletes clips copied before `cutoff`.
    func deleteOlder(than cutoff: Date) {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, "DELETE FROM clips WHERE ts < ?", -1, &stmt, nil) == SQLITE_OK else { return }
        defer { sqlite3_finalize(stmt) }
        sqlite3_bind_double(stmt, 1, cutoff.timeIntervalSince1970)
        sqlite3_step(stmt)
    }

    private func exec(_ sql: String) {
        sqlite3_exec(db, sql, nil, nil, nil)
    }
}
