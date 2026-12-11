import Foundation
import Security

/// The widget's copy of "Continue watching", kept in a keychain group the app and the widget share. (An App Group would be the
/// usual place, but it needs a paid developer account; a shared keychain group does not.)
enum WidgetStore {
    private static let service = "app.thraize.yume.widget"
    private static let account = "continue"

    private static var group: String? {
        // "<TEAM>.app.thraize.yume.shared": the team prefix is read from the app's own entitlements at run time.
        guard let prefix = Bundle.main.object(forInfoDictionaryKey: "AppIdentifierPrefix") as? String else { return nil }
        return prefix + "app.thraize.yume.shared"
    }

    private static func query() -> [String: Any] {
        var q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: account]
        if let group { q[kSecAttrAccessGroup as String] = group }
        return q
    }

    static func save(_ text: String) {
        let data = Data(text.utf8)
        let update: [String: Any] = [kSecValueData as String: data, kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock]
        if SecItemUpdate(query() as CFDictionary, update as CFDictionary) == errSecItemNotFound {
            SecItemAdd(query().merging(update) { $1 } as CFDictionary, nil)
        }
    }

    static func load() -> Data? {
        var q = query()
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: AnyObject?
        return SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess ? out as? Data : nil
    }
}
