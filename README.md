<div align="center">
  <img src="assets/banner.svg" alt="Library Management System — Java Swing and SQLite" width="100%">

  <br>

  <a href="https://github.com/LikhithTech/library-management-system/actions/workflows/ci.yml">
    <img src="https://github.com/LikhithTech/library-management-system/actions/workflows/ci.yml/badge.svg" alt="Java CI">
  </a>
  <img src="https://img.shields.io/badge/Java-17%2B-ED8B00?logo=openjdk&logoColor=white" alt="Java 17 or newer">
  <img src="https://img.shields.io/badge/UI-Java%20Swing-1f6feb" alt="Java Swing">
  <img src="https://img.shields.io/badge/Database-SQLite-003B57?logo=sqlite&logoColor=white" alt="SQLite">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="MIT License">
  </a>

  <h1>Library Management System</h1>
  <p>A local-first Java desktop application for library catalogue, circulation, fines, payments, and reporting.</p>
</div>

## Contents

- [Overview](#overview)
- [Features](#features)
- [Screenshots](#screenshots)
- [Technology](#technology)
- [Architecture](#architecture)
- [Project structure](#project-structure)
- [Goodreads dataset](#goodreads-dataset)
- [Installation and quick start](#installation-and-quick-start)
- [Build and run](#build-and-run)
- [Tests](#tests)
- [Security and privacy](#security-and-privacy)
- [Limitations and roadmap](#limitations-and-roadmap)
- [Contributing](#contributing)
- [Author and acknowledgments](#author-and-acknowledgments)

## Overview

The Library Management System brings common day-to-day library tasks into one Windows desktop application. Administrators can search and manage book titles and physical-copy counts, register members, issue and return books, track overdue fines and payments, and generate filtered reports with CSV export.

The application is built with Java Swing and JDBC, with SQLite storing data locally. Its database is created on first launch. The repository does **not** contain the developer's live database, administrator credentials, or personal member records. A fresh installation starts with no administrator or operational records; the administrator creates an account in the login screen.

The Goodreads CSV provides bibliographic catalogue metadata only. It does not contain this application's members, loans, fines, or payments. Imported entries start with one copy as an application default; libraries should adjust counts to match their real holdings.

## Features

| Area | Capabilities |
|---|---|
| Authentication | First-admin setup, salted PBKDF2-HMAC-SHA-256 password hashes, show/hide password |
| Dashboard | Database-backed catalogue, copy, circulation, member, overdue, and outstanding-fine summaries; recent activity |
| Catalogue | Search, pagination, add/edit/delete with restrictions, copy counts, availability |
| Members | Generated IDs, validation, active/inactive status, borrowing history |
| Circulation | Transactional issue and return, due dates, inventory updates, duplicate-loan protection |
| Fines and payments | Configurable daily rate, paise-based calculations, full/partial payments, payment history |
| Reports | Thirteen SQLite-backed report types, filters, paginated results, complete-result CSV export |
| Data handling | CSV import, UTF-8 export, prepared SQL statements, SQLite constraints and foreign keys |
| Responsiveness | Swing background workers for longer database and export operations |

## Screenshots

These are real application-window captures from a disposable database populated only with fictional example records. No live database, administrator password, real member details, or desktop background is included.

| Login | Dashboard |
|---|---|
| ![Administrator login](screenshots/login.png) | ![Library dashboard](screenshots/dashboard.png) |

| Book management | Member management |
|---|---|
| ![Book management](screenshots/book-management.png) | ![Member management](screenshots/member-management.png) |

| Issue book | Return book |
|---|---|
| ![Issue book](screenshots/issue-book.png) | ![Return book](screenshots/return-book.png) |

| Fine management | Reports and CSV export |
|---|---|
| ![Fine management](screenshots/fine-management.png) | ![Reports and CSV export](screenshots/reports.png) |

To recapture them on a Windows desktop, run `.\test\capture-repository-screenshots.ps1`. The script creates its demo database in a temporary directory and removes it when finished. Graphical screenshot tests require an interactive desktop and are not part of headless CI.

## Technology

| Component | Choice |
|---|---|
| Language | Java 17 or newer |
| Desktop UI | Java Swing |
| Persistence | SQLite through JDBC |
| Driver | Xerial `sqlite-jdbc` 3.55.0.0, Apache License 2.0 |
| Dataset | Goodreads Books CSV, listed as CC0: Public Domain on Kaggle |
| Build | JDK tools and Windows PowerShell scripts; no Maven or Gradle project |
| Automated tests | Java integration suite with disposable SQLite databases |
| CI | GitHub Actions on Windows with Temurin Java 17 |

Original project source and documentation are licensed under the [MIT License](LICENSE), with the author's approval. Third-party components remain under their own terms; see [third-party notices](THIRD_PARTY_NOTICES.md) and [dataset attribution](DATASET_ATTRIBUTION.md). The workflow badge reports the actual GitHub Actions status after the repository is published and the workflow has run.

## Architecture

The application uses a small layered structure: Swing views call services and DAOs; DAOs use prepared JDBC statements; SQLite owns durable local records. The importer reads a CSV separately, while reports can stream the full filtered result set to UTF-8 CSV.

```mermaid
flowchart LR
    Admin[Administrator] --> Swing[Java Swing views]
    Swing --> Services[Application services]
    Swing --> DAO[Data access objects]
    Services --> DAO
    DAO --> JDBC[JDBC prepared statements]
    JDBC --> DB[(SQLite database)]
    CSV[Goodreads CSV] --> Importer[Dataset importer]
    Importer --> DB
    DB --> Reports[Report service]
    Reports --> Export[UTF-8 CSV export]
```

### Database relationships

```mermaid
erDiagram
    ADMIN {
        int admin_id PK
        text username UK
        text password_hash
    }
    BOOKS {
        int book_id PK
        text title
        text isbn UK
        text isbn13 UK
        int total_copies
        int available_copies
    }
    MEMBERS {
        text member_id PK
        text name
        text status
    }
    ISSUED_BOOKS {
        text transaction_id PK
        int book_id FK
        text member_id FK
        text issue_date
        text due_date
        text return_date
        text status
    }
    FINES {
        int fine_id PK
        text transaction_id FK
        int fine_amount_cents
        int paid_amount_cents
        text payment_status
    }
    FINE_PAYMENTS {
        int payment_id PK
        int fine_id FK
        text payment_reference UK
        int amount_cents
    }
    ACTIVITY_LOGS {
        int log_id PK
        text activity_type
        text description
    }
    LIBRARY_SETTINGS {
        text setting_key PK
        text setting_value
    }
    BOOKS ||--o{ ISSUED_BOOKS : "is loaned in"
    MEMBERS ||--o{ ISSUED_BOOKS : "borrows"
    ISSUED_BOOKS ||--o| FINES : "may create"
    FINES ||--o{ FINE_PAYMENTS : "has payments"
```

### Application workflow

```mermaid
flowchart TD
    Start([Launch]) --> Init[Initialize SQLite schema]
    Init --> Login[Administrator login]
    Login --> Exists{Admin account exists?}
    Exists -- No --> Create[Create initial admin]
    Create --> Verify[Authenticate]
    Exists -- Yes --> Verify
    Verify --> Valid{Credentials valid?}
    Valid -- No --> Login
    Valid -- Yes --> Dashboard[Open dashboard]
    Dashboard --> Module[Choose a sidebar module]
    Module --> Work[Manage catalogue, members, circulation, fines, or reports]
    Work --> Dashboard
    Dashboard --> Logout{Log out?}
    Logout -- Yes --> Login
    Logout -- No --> Module
```

The academic report contains the complete system, use-case, data-flow, authentication, issue/return, payment, and Java class diagrams, along with the actual schema description: [Project documentation](docs/PROJECT_DOCUMENTATION.md).

## Project structure

```text
.
├── .github/
│   ├── ISSUE_TEMPLATE/
│   ├── PULL_REQUEST_TEMPLATE.md
│   └── workflows/ci.yml
├── .vscode/                    VS Code Java project settings
├── assets/banner.svg           Repository banner
├── database/                   Empty placeholder; runtime library.db is ignored
├── dataset/books.csv           CC0 Goodreads catalogue input
├── docs/                       Academic report, diagrams, and manual UI checklist
├── lib/                        Xerial SQLite JDBC driver (Apache 2.0)
├── screenshots/                Application-only captures with fictional data
├── src/
│   ├── dao/                    Prepared SQLite queries and persistence
│   ├── database/               Connection setup, schema, and import
│   ├── models/                 Book, member, transaction, and fine records
│   ├── services/               Circulation, fines, reports, and CSV workflows
│   ├── utils/                  Password and CSV utilities
│   ├── views/                  Login, dashboard, and Swing modules
│   ├── ImportDataset.java
│   └── Main.java
├── test/
│   ├── fixtures/               Small fictional CI catalogue
│   ├── Phase11IntegrationTest.java
│   ├── DashboardRuntimeSmokeTest.java
│   ├── RepositoryScreenshotTest.java
│   └── PowerShell test runners
├── CHANGELOG.md
├── CONTRIBUTING.md
├── DEMO.md
├── SECURITY.md
├── THIRD_PARTY_NOTICES.md
├── VIVA.md                     72 viva questions and answers
├── build.ps1
└── run.ps1
```

## Goodreads dataset

The project uses the [Goodreads Books dataset on Kaggle](https://www.kaggle.com/datasets/jealousleopard/goodreadsbooks), created by Soumik (`jealousleopard`). The Kaggle listing marks it **CC0: Public Domain**. The dataset creator notes that the records were collected through the Goodreads API and asks downstream users to review Goodreads' terms. Source and caveat details are recorded in [DATASET_ATTRIBUTION.md](DATASET_ATTRIBUTION.md).

The supplied CSV has 11,127 data rows and fields for book ID, title, authors, rating, ISBNs, language, pages, review counts, publication date, and publisher. The importer keeps the fields used by the app, preserves ISBNs as text, handles optional blanks and malformed records, and ignores duplicate keys. Ratings and review counts are not used as library inventory or circulation data.

## Installation and quick start

### Requirements

- Windows 10 or later with PowerShell.
- JDK 17 or newer on `PATH` (`java -version` and `javac -version`).
- Write permission in the checkout folder so SQLite can create `database/library.db`.

### Clone and launch

```powershell
git clone https://github.com/LikhithTech/library-management-system.git
Set-Location library-management-system
.\build.ps1
java -cp "bin;lib\*" ImportDataset "dataset\books.csv"
.\run.ps1
```

The first launch initializes the local SQLite schema. On the login screen, choose **Create Initial Admin**, create your own account, then log in. No default administrator credentials are included.

`database/library.db` is created locally and ignored by Git. The repository's dataset is used only when you explicitly run the importer. If you have personal member or circulation records, keep the database and backups private.

## Build and run

Compile the application:

```powershell
.\build.ps1
```

Start the application:

```powershell
.\run.ps1
```

Use another database for a demonstration or a test:

```powershell
$demoDatabase = Join-Path $env:TEMP "LibraryManagementDemo\demo.db"
.\run.ps1 -DatabasePath $demoDatabase
```

Import the catalogue into the selected database separately:

```powershell
java "-Dlibrary.db.path=$demoDatabase" -cp "bin;lib\*" ImportDataset "dataset\books.csv"
```

## Tests

Run the integration suite:

```powershell
.\test\run-tests.ps1
```

When both the ignored local database and the catalogue CSV are available, the runner snapshots the existing database and exercises the full 11,127-title baseline without modifying it. In a clean clone, or when explicitly requested, it uses the fictional fixture and disposable databases:

```powershell
.\test\run-tests.ps1 -UseFixture
```

The test suite covers schema setup, CSV import and duplicate handling, administrator hashing/login, dashboard statistics, catalogue and member operations, issue/return transactions, fines/payments, reports, CSV escaping, persistence, rollback, and database constraints. It records a baseline fingerprint and verifies that the supplied baseline database is unchanged.

The desktop login/navigation smoke test and screenshot capture require an interactive Windows session, so they are intentionally not reported as headless CI tests:

```powershell
.\test\run-dashboard-smoke.ps1
.\test\capture-repository-screenshots.ps1
```

See [the manual UI checklist](docs/MANUAL_UI_CHECKLIST.md) for additional visual checks.

## Security and privacy

- Passwords are stored as unique-salt PBKDF2-HMAC-SHA-256 hashes, not plaintext.
- User-controlled SQL values are passed through `PreparedStatement`.
- SQLite foreign keys, checks, transactions, and active-loan uniqueness protect related updates.
- Payments use integer paise for monetary calculations.
- CSV exports escape values and guard against spreadsheet formula interpretation.
- A new installation has no administrator credentials; create a private account locally.
- The live database, SQLite backups/journals, and generated class files are excluded from Git.
- Screenshots use fictional records and contain no password field values.

This is a local desktop application, not a hosted or multi-branch service. Anyone with operating-system access to the database file may be able to read or alter it. Follow the [security reporting instructions](SECURITY.md) for suspected vulnerabilities.

## Limitations and roadmap

**Current limitations**

- One local SQLite file, one administrator role, and no network synchronization.
- No password-reset workflow, barcode support, email reminders, printing, or PDF export.
- Catalogue metadata quality and encoding follow the source CSV; physical holdings must be verified and entered by the library.
- The Swing graphical tests need an interactive Windows desktop; the CI workflow runs the integration suite only.

**Possible future improvements**

- Role-based permissions and an administrator password-reset process.
- Optional barcode scanning and printable receipts.
- PDF reports and scheduled reminders.
- Cross-platform launch packaging and a tested installer with an embedded runtime.
- Broader automated UI coverage on supported desktop operating systems.

These are ideas, not features currently claimed by the application.

## Contributing

Issues and pull requests are welcome after publication. Please read [CONTRIBUTING.md](CONTRIBUTING.md), follow the [Code of Conduct](CODE_OF_CONDUCT.md), and run the fixture-based test suite before opening a pull request.

## Author and acknowledgments

**Author:** S LIKHITH<br>
**Project version:** v1.0.0

Thanks to the Xerial SQLite JDBC maintainers, the SQLite project, Kaggle, and the Goodreads dataset creator for their respective tools and dataset. This project is independent and is not affiliated with Goodreads or Kaggle.

Additional project materials:

- [Academic project documentation and system diagrams](docs/PROJECT_DOCUMENTATION.md)
- [Project demonstration guide](DEMO.md)
- [Viva questions and answers](VIVA.md)
- [Changelog](CHANGELOG.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)
