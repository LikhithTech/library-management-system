# Security Policy

## Supported version

Security reports are accepted for the latest published release.

## Reporting a vulnerability

Please do not publish credentials, a live database, member information, or exploit details in a public issue.

Use GitHub's **Report a vulnerability** option in the repository's Security tab when private vulnerability reporting is available. If it is not enabled, contact the maintainer through the [LikhithTech GitHub profile](https://github.com/LikhithTech) and ask for a private reporting channel. Include the affected version, impact, and a minimal reproduction that uses synthetic data.

Please allow the maintainer time to investigate and coordinate a fix before public disclosure. Do not send passwords, access tokens, or real library records.

## Data handling

The application stores its SQLite database locally. Users are responsible for restricting operating-system access to the database and protecting private backups. The repository excludes local SQLite database files and does not provide default administrator credentials.
