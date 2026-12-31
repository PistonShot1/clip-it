# Shipping on the Microsoft Store

The Store build is an MSIX package. Microsoft signs it, so people who install Clipward from the
Store don't see the SmartScreen warning, and no code-signing certificate is needed. The `.exe` and
`.msi` on GitHub are separate, unsigned, and still show the warning.

## Once

1. Reserve the name **Clipward** in [Partner Center](https://partner.microsoft.com/dashboard) as an
   **MSIX or PWA app**.
2. Copy three values from **Product identity** into `windows-store/identity.json`, exactly as shown
   (they aren't secret):

   | Partner Center | identity.json |
   |---|---|
   | Package/Identity/Name | `name` |
   | Package/Identity/Publisher (`CN=...`) | `publisher` |
   | Package/Properties/PublisherDisplayName | `publisherDisplayName` |

   While the file is empty, builds use a test identity and end in `_TEST.msix`. The Store refuses those.

## Each release

A release tag (`r1.0.4+13`) also runs `.github/workflows/windows-store.yml`. Download
`microsoft-store-package` from that run and upload the `.msix` in Partner Center. The workflow can
also be started by hand from the Actions tab.

The Store refuses a version it already has and needs the 4th number to be 0, so the build goes into
the 3rd: `1.0.4` build 13 becomes `1.0.4013.0`.

## What is in it

| File | |
|---|---|
| `windows-store/AppxManifest.xml` | Name, permissions, firewall rules, startup task |
| `windows-store/Assets/` | Start menu and Store icons, made from `src-tauri/icons/icon.png` |
| `scripts/windows/build-msix.ps1` | Builds the app and packs it |
| `scripts/windows/test-msix.ps1` | Installs the package and tries it (CI only: it trusts a test certificate) |

Differences from the `.exe`/`.msi`:

- **Open at login** appears in Settings. It is off until turned on, and Windows lists it under
  Settings > Apps > Startup.
- The package opens the firewall for TCP 47823 and mDNS on private and work networks, not public ones.
- Settings and history live in `%LOCALAPPDATA%\Packages\<package>` and go away on uninstall. The
  private key is in Credential Manager.
- It uses the WebView2 runtime that comes with Windows 11 and updated Windows 10. A Store package
  can't install it, so without it the app doesn't open.

x64 only. Windows 11 on ARM runs it through emulation.
