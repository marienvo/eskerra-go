# Security Policy

## Reporting a vulnerability

Please do not report security vulnerabilities through public issues or pull requests.

Instead, send a private report to:

**eskerrasecurity.17vew@passmail.net**

Please include as much relevant information as possible:

- A clear description of the issue
- Steps to reproduce it
- The affected area or feature
- Potential impact
- Any suggested fix, if known

Please avoid publicly disclosing the vulnerability until it has been reviewed and addressed.

## Dependency cooldown

New dependency versions wait until they are **at least 3 days old**. Malicious releases are usually
found and withdrawn within hours to a day, and three days also spans a weekend. A longer wait would
mostly hold back security fixes whose vulnerability is already public.

- Dependabot applies this to its version updates through `cooldown` in `.github/dependabot.yml`.
- Gradle has no such setting, so check the release date yourself before changing a version by hand.
- A reviewed, urgent security patch may skip the wait. Say so in the pull request.

## Pull requests for security fixes

Please do not open a pull request for a security fix before reporting the issue privately.

Security-related changes should be discussed privately first, so the fix can be handled carefully.