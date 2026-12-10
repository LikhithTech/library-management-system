# Library Management System — Initial Release

The v1.0.0 release brings the complete local desktop library workflow into one Java Swing application backed by SQLite and JDBC.

## Highlights

- First-admin setup and administrator login using salted PBKDF2-HMAC-SHA-256 password hashes.
- Searchable, paginated book and member management.
- Transactional book issuing and returns with inventory checks and due dates.
- Overdue fine calculation, configurable fine rate, partial/full payments, and payment history.
- Thirteen database-backed reports with filtering, pagination, and full-result UTF-8 CSV export.
- Goodreads catalogue import, activity history, database constraints, and foreign keys.
- Windows PowerShell build/run scripts, a fixture-based integration suite, and GitHub Actions CI.
- Academic project report, ten Mermaid system diagrams, demo guide, and 72 viva questions.

## Requirements

- Windows 10 or later with PowerShell.
- JDK 17 or newer.
- Write access to the application folder for the local SQLite database.

## Install and run

```powershell
git clone https://github.com/LikhithTech/library-management-system.git
Set-Location library-management-system
.\build.ps1
java -cp "bin;lib\*" ImportDataset "dataset\books.csv"
.\run.ps1
```

Create your own administrator account from the first-run login screen. The release contains no default credentials and no live member database.

## Verify

```powershell
.\test\run-tests.ps1 -UseFixture
```

## Known limitations

- The application uses one local SQLite database and has one administrator role.
- There is no network synchronization, password reset, barcode support, email reminder, PDF, or print workflow.
- The application requires an installed JDK; no tested installer or bundled Java runtime is included.
- GUI navigation and screenshot tests require an interactive Windows desktop and are not part of headless CI.

## Licensing

Original project source and documentation are under the MIT License. The Xerial SQLite JDBC artifact is Apache-2.0; the Goodreads Books CSV is identified as CC0 on Kaggle. See [third-party notices](THIRD_PARTY_NOTICES.md) and [dataset attribution](DATASET_ATTRIBUTION.md).
