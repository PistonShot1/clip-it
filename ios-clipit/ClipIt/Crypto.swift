import CryptoKit
import Foundation

/// Protocol v1 crypto (see PROTOCOL.md): P-256 ECDH -> HKDF-SHA256 -> AES-256-GCM,
/// plus the 6-digit pairing code.
enum Crypto {
    enum Failure: Error { case badKey, badMessage }

    static let aad = Data("clipit-v1".utf8)
    static let hkdfInfo = Data("clipit-v1-session".utf8)

    /// Uncompressed SEC1 (0x04 || X || Y), base64.
    static func publicB64(_ key: P256.KeyAgreement.PrivateKey) -> String {
        key.publicKey.x963Representation.base64EncodedString()
    }

    static func deriveKey(myPrivate: P256.KeyAgreement.PrivateKey, myId: String, peerId: String, peerPubB64: String) throws -> SymmetricKey {
        guard let raw = Data(base64Encoded: peerPubB64) else { throw Failure.badKey }
        let peer = try P256.KeyAgreement.PublicKey(x963Representation: raw)
        let shared = try myPrivate.sharedSecretFromKeyAgreement(with: peer)
        let (lo, hi) = myId < peerId ? (myId, peerId) : (peerId, myId)
        return shared.hkdfDerivedSymmetricKey(
            using: SHA256.self,
            salt: Data("\(lo)|\(hi)".utf8),
            sharedInfo: hkdfInfo,
            outputByteCount: 32
        )
    }

    static func pairingCode(myId: String, myPubB64: String, peerId: String, peerPubB64: String) -> String {
        let (a, b) = myId < peerId ? (myPubB64, peerPubB64) : (peerPubB64, myPubB64)
        let input = (Data(base64Encoded: a) ?? Data()) + (Data(base64Encoded: b) ?? Data())
        let d = Array(SHA256.hash(data: input))
        let n = (UInt32(d[0]) << 24) | (UInt32(d[1]) << 16) | (UInt32(d[2]) << 8) | UInt32(d[3])
        return String(format: "%06d", Int(n % 1_000_000))
    }

    /// Returns (nonceB64, ciphertext||tag B64).
    static func seal(key: SymmetricKey, plaintext: Data) throws -> (String, String) {
        let box = try AES.GCM.seal(plaintext, using: key, nonce: AES.GCM.Nonce(), authenticating: aad)
        let nonce = box.nonce.withUnsafeBytes { Data($0) }
        return (nonce.base64EncodedString(), (box.ciphertext + box.tag).base64EncodedString())
    }

    static func open(key: SymmetricKey, nonceB64: String, ctB64: String) throws -> Data {
        guard let n = Data(base64Encoded: nonceB64), n.count == 12,
              let ct = Data(base64Encoded: ctB64), ct.count >= 16 else { throw Failure.badMessage }
        let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: n), ciphertext: ct.dropLast(16), tag: ct.suffix(16))
        return try AES.GCM.open(box, using: key, authenticating: aad)
    }
}
