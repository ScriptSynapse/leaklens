# Synthetic test projects

Small invented projects for testing LEAKLENS and for trying it out. No credential in them has ever worked anywhere.

| Project | Purpose |
|---|---|
| `online-shop` | Contains mistakes that LEAKLENS should find, next to harmless text that it should ignore |
| `secure-service` | Handles credentials correctly, so LEAKLENS should find nothing |

Names between percent signs, such as `%STRIPE_KEY%`, are filled in by the tests in a temporary copy. The complete values are not stored here, because GitHub and other scanners would report them. Without the tests, LEAKLENS treats these names as references and ignores them.
