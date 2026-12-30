# Demonstration script

A live demonstration of about 10 minutes. It uses an invented online shop from this repository, so no real credential is ever shown. The numbers below were checked with version 1.0.0.

## Before the presentation

1. Run the application once while you are online, so that Maven has downloaded everything it needs:

   ```powershell
   mvn javafx:run
   ```

   Then close it. After this, `mvn -o javafx:run` also starts it without internet access.

2. Copy the sample project, so that you can change it freely:

   ```powershell
   Copy-Item src\test\resources\projects\online-shop "$HOME\online-shop" -Recurse
   ```

3. To begin with an empty dashboard, put your own scan history aside while LEAKLENS is closed. Skip a command if its folder does not exist:

   ```powershell
   Rename-Item "$env:LOCALAPPDATA\LEAKLENS" LEAKLENS-own
   ```

   The folder of version 1 must be put aside too, because LEAKLENS would copy it:

   ```powershell
   Rename-Item "$HOME\.leaklens" .leaklens-own
   ```

4. Open `online-shop` from your user folder in VS Code, and start LEAKLENS.

5. Keep the [screenshots](screenshots) ready in case something goes wrong.

## 1. The problem (1 minute)

**Show:** `.env.production` and `scripts/backup.py` in VS Code.

> Developers often leave passwords and keys in their code. Once they are shared, anyone with the code can use them. Large projects have thousands of files, so nobody can check them all by hand.
>
> LEAKLENS finds these credentials, explains how risky each one is, and follows them until they are fixed. It works entirely on this computer.

## 2. The first scan (2 minutes)

**Do:** on the empty dashboard, select **Scan a folder**. Choose `online-shop` in your user folder and select **Start scan**.

**Expect:** 6 potential credentials in 8 files: 5 High and 1 Medium. 3 harmless values were dismissed.

> Not every match is a leak. LEAKLENS dismissed placeholders such as `your-password-here`, and references such as `${DB_PASSWORD}`, because those are the correct way to do it.
>
> It also lists what it did not scan. A security tool should be honest about its gaps.

## 3. An explained score (2 minutes)

**Do:** select **View findings**, then the first row: the database password in `.env.production`, with a score of 77. Scroll through the details.

> The score is not a mystery. It adds five factors, and each one gives its reason. This is a database password, in a production file, and the same password was found in two places.
>
> The screen shows the file and line, but never the password. LEAKLENS does not store it.

**Do:** scroll to the recommended steps.

> Deleting the line is not enough, because the old value stays in the Git history. The password has to be changed.

## 4. Protecting the secret (1 minute)

**Do:** in the note field, type `The old password was copper-Lantern-58` and select **Save**.

**Expect:** the note is refused.

> LEAKLENS does not know the password, only its fingerprint: an HMAC-SHA256 with a random key. It calculates the fingerprint of the words in my note and recognises the secret.

**Do:** set the status to **Resolved**, change the note to `Password changed on the server` and select **Save**.

## 5. Fixing and scanning again (2 minutes)

**Do:** in VS Code, make two changes and save both files.

1. In `src/main/resources/application.yml`, replace `velvet-Harbor-31` with `${JWT_SECRET}`.
2. Create `scripts/release.js` with this line:

   ```js
   const releaseToken = "slate-Orchid-47";
   ```

**Do:** go back to **New Scan** and scan the same folder again. Then select **Compare with previous**.

**Expect:** 1 new, 0 recurring, 5 unchanged and 1 no longer detected.

> The JWT secret is gone, and a new token has appeared. If I only moved code to another line, it would still count as unchanged.

**Do:** open **Remediation**.

**Expect:** 1 under "Found after resolving" and 1 under "Gone, but not closed".

> I marked the database password as resolved, but it is still in the file. LEAKLENS noticed that.

## 6. The report (1 minute)

**Do:** open **Reports**, keep PDF and select **Save report...**. Then select **Open report**.

> The report contains the scores, changes and recommended steps, but no secret. I can send it to a colleague.

## 7. How it is built (1 minute)

**Show:** the diagrams in the [technical documentation](TECHNICAL_DOCUMENTATION.md), and `DetectionRule.java`.

> Every detection rule extends one abstract class, and the engine treats them all alike. That is polymorphism with a practical use: a new rule does not change the rest of the program.
>
> Up to four threads read files at the same time, and SQLite stores the history through prepared statements and transactions. More than 300 tests check the result.

## Questions you may be asked

| Question | Short answer |
|---|---|
| Other tools already find secrets. What is different? | The search itself is not new. LEAKLENS combines it with explained scores, history, remediation and local storage |
| Can it miss a secret? | Yes. No scanner finds everything, and the limits are documented |
| Why HMAC and not plain SHA-256? | Common passwords could be guessed and compared. Without the key, a guess cannot be checked |
| Why not encrypt the secrets? | Encrypted values can be decrypted. LEAKLENS only has to recognise them |
| Does it test whether a password works? | No. That could be illegal or cause damage, so scores are estimates |
| What happens if a file is locked? | It is listed as skipped and the scan continues |
| How do you prevent SQL injection? | Values are only passed as parameters of prepared statements |
| Why does the window not freeze? | Scans and database work run on other threads |
| Where are `HashMap`, `HashSet`, `TreeMap` and `ArrayList` used? | See [Java concepts](TECHNICAL_DOCUMENTATION.md#12-java-concepts) |
| How do you know that no secret is stored? | A test scans the sample project, then searches every file LEAKLENS wrote for each secret |

## If something goes wrong

| Problem | What to do |
|---|---|
| The application does not start | Run `mvn -version`. It must report Java 21 |
| Maven cannot download something | Use `mvn -o javafx:run` |
| The numbers differ | You probably scanned a changed copy. Delete it and copy the project again |
| Nothing else helps | Continue with the screenshots |

## Afterwards

Close LEAKLENS. If you put your own history aside, bring it back. These commands delete nothing: the demonstration's history stays in `LEAKLENS-demo`.

```powershell
Rename-Item "$env:LOCALAPPDATA\LEAKLENS" LEAKLENS-demo
```

```powershell
Rename-Item "$env:LOCALAPPDATA\LEAKLENS-own" LEAKLENS
```

```powershell
Rename-Item "$HOME\.leaklens-own" .leaklens
```

If you repeat the demonstration, first remove `LEAKLENS-demo` from `%LOCALAPPDATA%` and `online-shop` from your user folder.
