# Signing and software integrity

**Status:** the edition in the Microsoft Store is signed by the Store. The `.exe` on GitHub has no digital signature. There is no certificate, and none was created for tests.

| File | Signature | What it means |
|---|---|---|
| `.msix` for the Store | Microsoft signs it after certification | No certificate is needed |
| `.exe` on GitHub | None | Windows warns before it starts. Users can only compare the SHA-256 value |

For a release in the Store alone, nothing has to be bought.

## Sign the `.exe` later

1. **Get a certificate** for code signing from an authority in the [Microsoft Trusted Root Program](https://learn.microsoft.com/en-us/security/trusted-root/participants-list), or use a signing service. The authority verifies your identity. A certificate you create yourself does not remove the warning.
2. **Keep the key on hardware or in the service.** It never belongs in this repository, in a script or in a chat.
3. **Sign the program first.** `LEAKLENS.exe` in `target\image` has to be signed before the installer is packed, and then the installer itself. The build script would need a pause between both steps.
4. **Add a timestamp,** so the signature stays valid after the certificate expires.

```powershell
signtool sign /fd SHA256 /tr <timestamp address of the authority> /td SHA256 /a LEAKLENS-2.2.0.exe
```

5. **Check the result:**

```powershell
signtool verify /pa /v LEAKLENS-2.2.0.exe
```

6. **Create the SHA-256 file last,** because signing changes the file.

Even with a signature, Windows can warn until enough people have used the file.

## Integrity today

| Measure | State |
|---|---|
| SHA-256 file for each installer | Created by `build-installer.ps1` and published with the release |
| Fixed versions of all libraries and Maven plugins | Yes, in `pom.xml` |
| Downloaded libraries are compared with a checksum | Maven checks them during the download |
| GitHub Actions fixed to exact commits | Yes |
| Known vulnerabilities | None in the [OSV database](https://osv.dev) on 30 December 2026 |
| Two builds give the same installer | **No.** The packages contain times and random identifiers. The program inside is the same |
