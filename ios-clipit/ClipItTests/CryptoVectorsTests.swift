import CryptoKit
import XCTest
@testable import ClipIt

/// Same fixed vectors as tools/test_vectors.py and the Rust/Kotlin tests.
final class CryptoVectorsTests: XCTestCase {
    let aId = "11111111-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    let bId = "22222222-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
    let aPub = "BGD+1LolWp0xyWHrdMY1bWjASbiSO2H6bOZpYi5g8p+2eQP+EAi4vJmkGunpVii8ZPLxsgwtfp9Rd6PClNRGIpk="
    let bPub = "BOJm3f3BJmjbMNTKPo93SUMsQWBE8tK4wQvz1AEq7/qKv6hkBKLp/+Z9R8WH73qXp/RWuGO00Cz8aSiXOrWxyzk="

    private func hex(_ s: String) -> Data {
        var d = Data()
        var i = s.startIndex
        while i < s.endIndex {
            let j = s.index(i, offsetBy: 2)
            d.append(UInt8(s[i..<j], radix: 16)!)
            i = j
        }
        return d
    }

    private var bKey: P256.KeyAgreement.PrivateKey {
        try! P256.KeyAgreement.PrivateKey(rawRepresentation: hex("0f56db78ca460b055c500064824bed999a25aaf48ebb519ac201537b85479813"))
    }

    func testPublicKeyEncoding() {
        XCTAssertEqual(Crypto.publicB64(bKey), bPub)
    }

    func testSessionKeyMatchesReference() throws {
        let key = try Crypto.deriveKey(myPrivate: bKey, myId: bId, peerId: aId, peerPubB64: aPub)
        XCTAssertEqual(key.withUnsafeBytes { Data($0) }, hex("6ed41c176ac8601354432d50b000327f761213401b1e3c5629fbcda7c08c7285"))
    }

    func testPairingCodeMatchesReference() {
        XCTAssertEqual(Crypto.pairingCode(myId: aId, myPubB64: aPub, peerId: bId, peerPubB64: bPub), "409611")
        XCTAssertEqual(Crypto.pairingCode(myId: bId, myPubB64: bPub, peerId: aId, peerPubB64: aPub), "409611")
    }

    func testDecryptsReferenceCiphertext() throws {
        let key = try Crypto.deriveKey(myPrivate: bKey, myId: bId, peerId: aId, peerPubB64: aPub)
        let plain = try Crypto.open(
            key: key,
            nonceB64: "AAECAwQFBgcICQoL",
            ctB64: "mlaXO+G9MMkF+4C+Cp5MEYFwrQl+0/75Wwu0F73NlGQLHRhPCd5k3m4edg5Uhm4v+7M4Yw1Xk4kuIrNpYhLMbcrQCmwfONFtnyIAi9d1"
        )
        let payload = try JSONDecoder().decode(ClipPayload.self, from: plain)
        XCTAssertEqual(payload.text, "hello from clip it")
    }

    func testSealOpenRoundTrip() throws {
        let key = SymmetricKey(size: .bits256)
        let (n, c) = try Crypto.seal(key: key, plaintext: Data("hi".utf8))
        XCTAssertEqual(try Crypto.open(key: key, nonceB64: n, ctB64: c), Data("hi".utf8))
    }

    func testMessageParsing() {
        let hello = Msg.parse(Data(#"{"type":"hello","v":1,"id":"x","name":"Mac","platform":"desktop","pub":"abc"}"#.utf8))
        XCTAssertEqual(hello, .hello(id: "x", name: "Mac", platform: "desktop", pub: "abc"))
        XCTAssertEqual(Msg.parse(Msg.pairAccept.json()), .pairAccept)
        XCTAssertNil(Msg.parse(Data(#"{"type":"nope"}"#.utf8)))
    }
}
