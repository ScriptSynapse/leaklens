# Release readiness of version 2.1.1

State on 31 December 2026. Version 2.1.1 is [released on GitHub](https://github.com/ScriptSynapse/leaklens/releases/tag/v2.1.1) and [in the Microsoft Store](https://apps.microsoft.com/detail/9NFW62029HNP). Version 2.2.0 has a [test report of its own](TEST_REPORT_2.2.0.md).

**Verdict: PUBLISHED.** Microsoft certified version 2.1.1, and its Store page can be opened without signing in. Some tests are still open, see below.

| Word | Meaning |
|---|---|
| Implemented | The code or document exists |
| Tested | Automated tests passed |
| Verified | Also checked with the packaged program, or by examining the result |
| Pending | Needs an action outside this repository |

| Category | Required | State | Evidence |
|---|---|---|---|
| Core application | Verified | **Verified** | 444 tests, packaged program |
| Secret detection | Verified | **Tested** | Sample projects with an exact list of expected findings. Not repeated in the packaged program |
| Git history investigation | Verified | **Verified** | Tests, hostile repositories, packaged program |
| Exposure forensics | Verified | **Verified** | Tests, packaged program, screenshots |
| Secret redaction | Verified | **Verified** | `SecretCanaryTest`. The files of the packaged program were searched as well |
| Fingerprint protection | Verified | **Verified** | `LostHistoryTest`, `FingerprintTest`, packaged program without its key. The key is not encrypted, for [these reasons](TECHNICAL_DOCUMENTATION.md#11-security) |
| Database migrations | Verified | **Verified** | Real data from 1.0.0 and 2.0.0 in tests, and from 2.1.0 in the packaged program |
| Automated tests | Passed | **Passed** | 444 of 444, from a clean copy |
| Windows 11 installation | Verified | **Partly** | Both editions were installed on the publisher's computer, and confirmed there. Not on a clean computer |
| Upgrade and uninstall | Verified | **Partly** | The update from 2.1.0 is confirmed, including the real history. So is uninstalling the `.exe` edition, which kept the history. Uninstalling the Store edition is not |
| Java runtime packaging | Verified | **Implemented** | The program uses its own Java. A computer without Java is missing as proof |
| MSIX package | Validated | **Verified** | Certified by Microsoft, installed from the Store and started. The App Certification Kit was not run by the publisher |
| Privacy policy | Published | **Published** | [On `main`](https://github.com/ScriptSynapse/leaklens/blob/main/PRIVACY.md) |
| Licence review | Complete | **Complete** | [Audit](RELEASE_AUDIT.md#9-dependencies-and-licences), notices completed. This is not legal advice |
| Code signing | Verified or pending | **Partly** | The Store edition is signed by the Store. The `.exe` is [not signed](RELEASE_SIGNING.md) |
| Store listing | Complete | **Published** | [Store page](https://apps.microsoft.com/detail/9NFW62029HNP), with these [texts and images](MICROSOFT_STORE_LISTING.md) |
| Continuous integration | – | **Passed** | 444 of 444 tests on GitHub, in the [first run](https://github.com/ScriptSynapse/leaklens/actions/runs/52746218888) and [on `main`](https://github.com/ScriptSynapse/leaklens/actions/runs/52747341260) |
| Microsoft certification | Pending or passed | **Passed** | Submitted on 30 December 2026, in the Store on 31 December 2026 |

## What is left, in order

| # | Step | Who |
|---|---|---|
| 1 | Push the branch, so the tests run on GitHub for the first time | Done on 30 December 2026 |
| 2 | Build the final installer from `main` | Done on 30 December 2026. The program in it is the one that the publisher tested; only the packed copy of `pom.xml` differs |
| 3 | Go through the [installation tests](WINDOWS_INSTALLATION_TESTS.md#to-do-by-hand), best on a clean computer | **Open:** publisher, with both editions |
| 4 | Merge into `main` and release 2.1.1 on GitHub, because 2.1.0 contains the defect with the key | Done on 30 December 2026 |
| 5 | Turn on **private vulnerability reporting** in the settings of the repository, which the security policy refers to | Done on 30 December 2026 |
| 6 | Open an account in Partner Center and reserve the name | Done on 30 December 2026 |
| 7 | Build the package with the assigned identity | Done on 30 December 2026 |
| 8 | Submit it to the Microsoft Store | Done on 30 December 2026. It is public |

## In Partner Center

1. Open [Microsoft's guide to developer accounts](https://learn.microsoft.com/en-us/windows/apps/publish/partner-center/open-a-developer-account) and create an individual account. Microsoft states that registration is free and verifies your identity.
2. Create a new product of the type **MSIX or PWA app** and reserve the name **LEAKLENS**.
3. Open **Product management > Product identity**. Copy `Package/Identity/Name`, `Package/Identity/Publisher` and `PublisherDisplayName` for [`build-msix.ps1`](MICROSOFT_STORE_PACKAGING.md#build).
4. Start a submission. Choose the price **Free**, and a private audience for the first time.
5. Under properties, enter the category, the address of the privacy policy and the support address.
6. Answer the questions for the age rating yourself.
7. Upload the `.msix` file and explain `runFullTrust` with the [prepared text](MICROSOFT_STORE_PACKAGING.md#structure).
8. Enter the [texts and images](MICROSOFT_STORE_LISTING.md) and the notes for certification.
9. Submit. Install LEAKLENS from the Store yourself before you make it public.

Names of menus can change. Never share your password or verification codes.
