# Contributing

Bug reports, corrections and ideas are welcome.

## Report a problem

Open an [issue](https://github.com/ScriptSynapse/leaklens/issues) with the version, the steps and what you expected. Never include real credentials, not even old ones. For vulnerabilities, follow the [security policy](SECURITY.md) instead.

## Change the code

You need Windows, [JDK 21](https://adoptium.net/temurin/releases/?version=21), [Maven 3.9 or later](https://maven.apache.org/download.cgi) and [Git](https://git-scm.com/downloads).

1. Fork the repository and create a branch.
2. Start LEAKLENS with `mvn javafx:run`. While the version ends in `-SNAPSHOT`, it uses a data folder of its own.
3. Make the change, with a test that fails without it.
4. Run `mvn test`. All tests must pass, without compiler warnings.
5. Open a pull request that explains why the change is needed.

## Rules

- LEAKLENS works locally. It never opens network connections and never tests a credential.
- A detected value must never be stored, logged, shown or exported.
- Scanned content is untrusted. It is never executed, and reading it needs limits.
- Absence is only claimed if everything was examined. If not, the result is "Not verified".
- Every SQL value is a parameter.
- Test credentials are invented, and joined from parts so that no scanner reports them.
- Database scripts that were released never change. Add a new one instead.
- Ask in an issue before adding a library.

The [technical documentation](docs/TECHNICAL_DOCUMENTATION.md) describes the structure of the code.

Contributions are published under the [MIT License](LICENSE).
