# Library Management System — Project Documentation

**Project author:** S LIKHITH<br>
**Project type:** Java engineering mini-project
**Implementation:** Java Swing, JDBC, SQLite

## Abstract

The Library Management System is a desktop application for organizing common library operations in one local database. An administrator can search and manage book titles and copy counts, register members, issue and return books, calculate overdue fines, record payments, view reports, and export report results to CSV. The Swing interface calls Java data-access objects that use JDBC and SQLite. Database transactions protect operations that update more than one related record, such as a loan together with inventory. The project includes a Goodreads Books CSV importer for catalogue metadata and a repeatable integration test suite. The dataset provides book metadata only; member and circulation data are managed separately by the library.

## 1. Introduction

Libraries need reliable records of what they own, who may borrow materials, which copies are currently out, and whether returned books have outstanding fines. A collection of separate paper records or spreadsheets can be slow to search and difficult to keep consistent. This project demonstrates how a small desktop information system can combine those tasks using Java, a graphical interface, and a relational database.

The software is intended as an educational mini-project and a local administrative tool. It is not a hosted or multi-branch library platform.

## 2. Problem statement

Manual tracking makes it difficult to answer basic questions quickly: how many copies are available, which member borrowed a title, when it is due, and what balance remains on a fine. Updating a loan record without updating inventory can create incorrect counts. This project addresses that problem by storing catalogue and circulation data together and applying database checks and transactions to connected changes.

## 3. Objectives

1. Build a clear Java Swing interface for library administration.
2. Store catalogue, members, circulation, fines, payments, settings, and activity history in SQLite.
3. Search and page through records without loading the complete catalogue into the interface.
4. Validate issue and return operations and keep copy counts consistent.
5. Calculate overdue fines and maintain payment history.
6. Provide useful reports and safe CSV export.
7. Import bibliographic metadata from a Kaggle CSV dataset.
8. Verify important workflows with repeatable tests on disposable databases.

## 4. Existing system

In a basic manual approach, a library may keep catalogue entries, member registrations, issue dates, return dates, and fine receipts in paper registers or different spreadsheets. This can lead to duplicated data, inconsistent updates, slow searching, and limited reporting. This comparison describes the general problem; it does not assert that every library uses the same process.

## 5. Proposed system

The proposed application uses one SQLite database behind a Java Swing desktop interface. The administrator signs in, then selects a module from the sidebar. DAO classes execute prepared SQL statements. Services coordinate business rules. Transaction boundaries protect issue, return, payment, setting, and import work. Paginated tables and Swing workers help keep the interface responsive during database operations.

## 6. Requirements

### Hardware

- A Windows computer capable of running a supported Java 17+ runtime.
- At least 4 GB RAM recommended for a development workstation.
- Disk space for the project, SQLite driver, local database, and optional backups.
- A display with enough space for the resizable application window. Manual layout checks should include a smaller laptop resolution.

These are practical project recommendations, not measured minimum benchmarks.

### Software

- Windows 10 or later and Windows PowerShell.
- JDK 17 or later (`java`, `javac`).
- SQLite JDBC JAR included under `lib/`.
- VS Code with Java support is optional; the application can be built from PowerShell.

## 7. System architecture

### Layered architecture

```mermaid
flowchart LR
    Admin[Administrator]
    UI[Java Swing Views]
    Services[Application Services]
    DAO[DAO / Prepared JDBC]
    DB[(SQLite Database)]
    Importer[CSV Import Utility]
    CSV[books.csv]
    Export[UTF-8 CSV Export]

    Admin --> UI
    UI --> Services
    UI --> DAO
    Services --> DAO
    DAO --> DB
    CSV --> Importer
    Importer --> DB
    DB --> DAO
    Services --> Export
    DAO --> Export
```

The GUI's list panels use `SwingWorker` for longer queries and writes. The report exporter streams the complete filtered report to a temporary UTF-8 CSV file before installing the destination file.

### Application workflow

```mermaid
flowchart TD
    Start([Start])
    Init[Initialize or migrate SQLite schema]
    Login[Show administrator login]
    First{Administrator exists?}
    Create[Create initial administrator]
    Auth[Authenticate username and password]
    Valid{Credentials valid?}
    Dash[Open dashboard]
    Choose[Choose sidebar module]
    Action[Manage catalogue, members, loans, fines, or reports]
    Logout{Logout?}
    End([Close application])
    Start --> Init --> Login --> First
    First -- No --> Create --> Auth
    First -- Yes --> Auth
    Auth --> Valid
    Valid -- No --> Login
    Valid -- Yes --> Dash --> Choose --> Action --> Logout
    Logout -- No --> Choose
    Logout -- Yes --> Login
    Login --> End
```

### Use case diagram

```mermaid
flowchart LR
    Admin[Administrator]
    subgraph LMS[Library Management System]
        Login((Create initial admin / log in))
        Dashboard((View dashboard))
        Books((Manage books))
        Members((Manage members))
        Issue((Issue book))
        Return((Return book))
        Fine((Manage fines and payments))
        Reports((Generate and export reports))
        Logout((Log out))
    end
    Admin --> Login
    Admin --> Dashboard
    Admin --> Books
    Admin --> Members
    Admin --> Issue
    Admin --> Return
    Admin --> Fine
    Admin --> Reports
    Admin --> Logout
```

### Data-flow diagram

```mermaid
flowchart LR
    Admin[Administrator]
    P1((1. Authenticate))
    P2((2. Manage catalogue / members))
    P3((3. Issue / return))
    P4((4. Fine / payment))
    P5((5. Reports / export))
    D1[(Admin)]
    D2[(Books)]
    D3[(Members)]
    D4[(Issued books)]
    D5[(Fines / fine payments)]
    D6[(Settings / activity logs)]
    File[(CSV report)]
    Admin -->|credentials| P1
    P1 <--> D1
    Admin -->|book and member forms| P2
    P2 <--> D2
    P2 <--> D3
    P2 --> D6
    Admin -->|member, title, action| P3
    P3 <--> D2
    P3 <--> D3
    P3 <--> D4
    P3 --> D5
    P3 --> D6
    Admin -->|payment details| P4
    P4 <--> D5
    P4 --> D6
    Admin -->|report type and filters| P5
    P5 --> D2
    P5 --> D3
    P5 --> D4
    P5 --> D5
    P5 --> D6
    P5 -->|complete filtered rows| File
```

### Administrator authentication flowchart

```mermaid
flowchart TD
    Open([Open login])
    Lookup[Check admin table asynchronously]
    Exists{Admin account exists?}
    Setup[Enter username and password twice]
    Validate{Input valid and password at least 8 chars?}
    Store[Create random-salt PBKDF2 hash and insert]
    Credentials[Enter username and password]
    Verify[Load stored hash and verify PBKDF2]
    Match{Match?}
    Dashboard[Open dashboard]
    Error[Show safe error; keep login available]
    Open --> Lookup --> Exists
    Exists -- No --> Setup --> Validate
    Validate -- No --> Error --> Setup
    Validate -- Yes --> Store --> Credentials
    Exists -- Yes --> Credentials
    Credentials --> Verify --> Match
    Match -- Yes --> Dashboard
    Match -- No --> Error --> Credentials
```

### Book issuing flowchart

```mermaid
flowchart TD
    Start([Select Issue Book])
    Member[Search and select member]
    Book[Search and select title]
    Active{Member active?}
    Stock{Available copies > 0?}
    Duplicate{Active loan already exists for member and title?}
    Confirm{Administrator confirms?}
    Tx[Begin transaction]
    Decrement[Conditionally decrement available copy]
    Insert[Insert loan with issue and due dates]
    Log[Insert activity log]
    Commit[Commit transaction]
    Rollback[Rollback and show error]
    Done([Show success and refresh views])
    Start --> Member --> Book --> Active
    Active -- No --> Rollback
    Active -- Yes --> Stock
    Stock -- No --> Rollback
    Stock -- Yes --> Duplicate
    Duplicate -- Yes --> Rollback
    Duplicate -- No --> Confirm
    Confirm -- No --> Done
    Confirm -- Yes --> Tx --> Decrement --> Insert --> Log --> Commit --> Done
    Decrement -. error .-> Rollback
    Insert -. error .-> Rollback
    Log -. error .-> Rollback
```

### Book returning flowchart

```mermaid
flowchart TD
    Start([Select active loan])
    Details[Review member, book, issue date, and due date]
    Confirm{Confirm return?}
    Tx[Begin transaction]
    Mark[Mark loan returned and set return date]
    Fine{Past due date?}
    Calc[Calculate overdue days and current fine rate]
    SaveFine[Insert finalized fine using cent values]
    Restore[Restore one copy without exceeding total copies]
    Log[Record return activity]
    Commit[Commit transaction]
    Rollback[Rollback and report failure]
    Done([Refresh dashboard, catalogue, and history])
    Start --> Details --> Confirm
    Confirm -- No --> Done
    Confirm -- Yes --> Tx --> Mark --> Fine
    Fine -- Yes --> Calc --> SaveFine --> Restore
    Fine -- No --> Restore
    Restore --> Log --> Commit --> Done
    Mark -. error .-> Rollback
    SaveFine -. error .-> Rollback
    Restore -. error .-> Rollback
    Log -. error .-> Rollback
```

### Fine payment flowchart

```mermaid
flowchart TD
    Select[Select outstanding fine]
    Amount[Enter payment amount]
    Validate{Positive and no greater than balance?}
    Confirm{Confirm payment?}
    Tx[Begin database transaction]
    Idempotency[Check unique request key]
    Ledger[Insert payment reference and amount in paise]
    Balance[Update paid amount and PAID / PARTIAL status]
    Log[Write activity log]
    Commit[Commit]
    Error[Reject or rollback; show message]
    Done([Refresh totals and payment history])
    Select --> Amount --> Validate
    Validate -- No --> Error
    Validate -- Yes --> Confirm
    Confirm -- No --> Select
    Confirm -- Yes --> Tx --> Idempotency --> Ledger --> Balance --> Log --> Commit --> Done
    Idempotency -. duplicate request .-> Error
    Ledger -. failure .-> Error
    Balance -. failure .-> Error
    Log -. failure .-> Error
```

### Entity-relationship diagram

```mermaid
erDiagram
    ADMIN {
        INTEGER admin_id PK
        TEXT username UK
        TEXT password_hash
        TEXT created_at
    }
    BOOKS {
        INTEGER book_id PK
        TEXT title
        TEXT isbn
        TEXT isbn13
        INTEGER total_copies
        INTEGER available_copies
    }
    MEMBERS {
        TEXT member_id PK
        TEXT name
        TEXT status
    }
    ISSUED_BOOKS {
        TEXT transaction_id PK
        INTEGER book_id FK
        TEXT member_id FK
        TEXT issue_date
        TEXT due_date
        TEXT return_date
        TEXT status
    }
    FINES {
        INTEGER fine_id PK
        TEXT transaction_id FK_UK
        INTEGER fine_amount_cents
        INTEGER paid_amount_cents
        TEXT payment_status
    }
    FINE_PAYMENTS {
        INTEGER payment_id PK
        INTEGER fine_id FK
        TEXT payment_reference UK
        TEXT request_key UK
        INTEGER amount_cents
        TEXT payment_date
    }
    ACTIVITY_LOGS {
        INTEGER log_id PK
        TEXT activity_type
        TEXT description
        TEXT created_at
    }
    LIBRARY_SETTINGS {
        TEXT setting_key PK
        TEXT setting_value
    }
    BOOKS ||--o{ ISSUED_BOOKS : has_loans
    MEMBERS ||--o{ ISSUED_BOOKS : borrows
    ISSUED_BOOKS ||--o| FINES : may_create
    FINES ||--o{ FINE_PAYMENTS : receives
```

`admin`, `activity_logs`, and `library_settings` have no foreign-key relationship to another table. `fines.transaction_id` is unique, so at most one fine is stored for a loan.

### Java class diagram

```mermaid
classDiagram
    class Main
    class ImportDataset
    class LoginFrame
    class DashboardFrame
    class BookManagementPanel
    class MemberManagementPanel
    class IssueBookPanel
    class ReturnBookPanel
    class FineManagementPanel
    class ReportsPanel
    class AdminDAO
    class BookDAO
    class MemberDAO
    class DashboardDAO
    class TransactionDAO
    class FineDAO
    class ReportDAO
    class LibraryService
    class FineService
    class ReportService
    class CSVExporter
    class DatabaseInitializer
    class DBConnection
    class DatasetImporter
    class CsvParser
    class PasswordUtils
    class Book
    class Member
    class Transaction
    class Fine
    Main --> DatabaseInitializer
    Main --> LoginFrame
    LoginFrame --> AdminDAO
    LoginFrame --> DashboardFrame
    DashboardFrame --> DashboardDAO
    DashboardFrame --> BookManagementPanel
    DashboardFrame --> MemberManagementPanel
    DashboardFrame --> IssueBookPanel
    DashboardFrame --> ReturnBookPanel
    DashboardFrame --> FineManagementPanel
    DashboardFrame --> ReportsPanel
    AdminDAO --> PasswordUtils
    BookManagementPanel --> BookDAO
    MemberManagementPanel --> MemberDAO
    IssueBookPanel --> LibraryService
    IssueBookPanel --> TransactionDAO
    ReturnBookPanel --> TransactionDAO
    FineManagementPanel --> FineService
    FineService --> FineDAO
    ReportsPanel --> ReportService
    ReportsPanel --> CSVExporter
    ReportService --> ReportDAO
    BookDAO --> DBConnection
    MemberDAO --> DBConnection
    TransactionDAO --> DBConnection
    FineDAO --> DBConnection
    ReportDAO --> DBConnection
    ImportDataset --> DatasetImporter
    DatasetImporter --> CsvParser
    DatasetImporter --> DBConnection
    BookDAO ..> Book
    MemberDAO ..> Member
    TransactionDAO ..> Transaction
    FineDAO ..> Fine
```

### Database/reporting notes

- **Current implemented tables:** `admin`, `books`, `members`, `issued_books`, `fines`, `fine_payments`, `activity_logs`, and `library_settings`.
- On each connection `DBConnection` enables SQLite foreign keys and sets a 5-second busy timeout.
- `DatabaseInitializer` creates tables idempotently, adds `books.num_pages` and cent-valued fine columns when missing, backfills legacy fine values, installs indexes, and inserts default settings without replacing existing values.
- A dataset import is explicit (`ImportDataset`); GUI startup initializes the database but does not automatically import the CSV.

### Table details

Types below are SQLite declared types. SQLite uses dynamic typing; `CHECK`, `NOT NULL`, uniqueness, and foreign-key rules provide additional enforcement.

#### `admin`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `admin_id` | INTEGER | PK, autoincrement | Internal administrator key. |
| `username` | TEXT | UNIQUE, NOT NULL | Login name. |
| `password_hash` | TEXT | NOT NULL | Encoded PBKDF2 algorithm, work factor, salt, and derived key. |
| `created_at` | TEXT | `datetime('now')`, NOT NULL | Creation timestamp. |

#### `books`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `book_id` | INTEGER | PK, autoincrement | Catalogue key; CSV import supplies its source `bookID`. |
| `title` | TEXT | NOT NULL | Book title. |
| `authors` | TEXT | nullable | Author string from source/catalogue. |
| `isbn` | TEXT | nullable | ISBN-10/text identifier. |
| `isbn13` | TEXT | nullable | ISBN-13/text identifier. |
| `publisher` | TEXT | nullable | Publisher. |
| `publication_date` | TEXT | nullable | Source publication date as text. |
| `language_code` | TEXT | nullable | Source language code. |
| `average_rating` | REAL | nullable | Dataset rating where parseable. |
| `num_pages` | INTEGER | nullable | Page count; if present, must be non-negative. |
| `total_copies` | INTEGER | `0`, NOT NULL | Locally maintained total physical copies; non-negative. |
| `available_copies` | INTEGER | `0`, NOT NULL | Locally maintained in-shelf count; non-negative and no greater than total. |

Nonempty `isbn` and `isbn13` values each have a partial unique index. Empty identifiers can coexist; title/author matching is also used to flag duplicate additions in application logic.

#### `members`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `member_id` | TEXT | PK | Generated identifier used in loans. |
| `name` | TEXT | NOT NULL | Member name. |
| `department` | TEXT | nullable | Department or program. |
| `email` | TEXT | nullable | Contact email; validated by the application when supplied. |
| `phone` | TEXT | nullable | Contact number; validated by the application when supplied. |
| `registration_date` | TEXT | `date('now')`, NOT NULL | Registration date. |
| `status` | TEXT | `ACTIVE`, NOT NULL | `ACTIVE` or `INACTIVE`. |

#### `issued_books`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `transaction_id` | TEXT | PK | Generated unique loan identifier. |
| `book_id` | INTEGER | FK, NOT NULL | References `books.book_id`, update cascades, delete restricted. |
| `member_id` | TEXT | FK, NOT NULL | References `members.member_id`, update cascades, delete restricted. |
| `issue_date` | TEXT | NOT NULL | Issue date. |
| `due_date` | TEXT | NOT NULL | Due date calculated using configured borrowing period. |
| `return_date` | TEXT | nullable | Set on successful return. |
| `status` | TEXT | `ISSUE`, NOT NULL | `ISSUE`, `OVERDUE`, or `RETURNED`. |

A partial unique index on `(member_id, book_id)` for `ISSUE` and `OVERDUE` states prevents duplicate active borrowing of the same title by one member.

#### `fines`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `fine_id` | INTEGER | PK, autoincrement | Fine row key. |
| `transaction_id` | TEXT | UNIQUE FK, NOT NULL | One fine at most per loan; references `issued_books.transaction_id`; deletion restricted. |
| `fine_amount` | REAL | `0`, NOT NULL | Retained legacy amount column. |
| `paid_amount` | REAL | `0`, NOT NULL | Retained legacy paid amount column. |
| `payment_status` | TEXT | `UNPAID`, NOT NULL | `UNPAID`, `PARTIAL`, or `PAID`. |
| `payment_date` | TEXT | nullable | Date recorded by fine/payment workflow. |
| `fine_amount_cents` | INTEGER | `0`, NOT NULL | Exact total fine in paise; non-negative. |
| `paid_amount_cents` | INTEGER | `0`, NOT NULL | Exact paid amount in paise; non-negative. The payment workflow prevents it from exceeding the total fine. |

The initializer adds the two cent columns to older databases and backfills them from legacy values. Current financial calculations use cents, not binary floating point.

#### `fine_payments`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `payment_id` | INTEGER | PK, autoincrement | Payment row key. |
| `fine_id` | INTEGER | FK, NOT NULL | References `fines.fine_id`; deletion restricted. |
| `payment_reference` | TEXT | UNIQUE, NOT NULL | Display reference generated per payment. |
| `request_key` | TEXT | UNIQUE, NOT NULL | Idempotency key preventing duplicate submission processing. |
| `amount_cents` | INTEGER | NOT NULL | Payment in paise; strictly greater than zero. |
| `payment_date` | TEXT | `date('now')`, NOT NULL | Payment date. |

#### `activity_logs`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `log_id` | INTEGER | PK, autoincrement | Activity key. |
| `activity_type` | TEXT | NOT NULL | Event category such as issue, return, payment, setting change, or export. |
| `description` | TEXT | NOT NULL | Human-readable event description. |
| `created_at` | TEXT | `datetime('now')`, NOT NULL | Activity timestamp. |

#### `library_settings`

| Column | Type | Key/default | Rules and purpose |
|---|---|---|---|
| `setting_key` | TEXT | PK | Setting name. |
| `setting_value` | TEXT | NOT NULL | Setting value stored as text and validated by the service. |

Initial rows: `borrowing_period_days = 14`, `fine_per_day = 5`. Settings are not reset when the application restarts.

### Indexes declared by `DatabaseInitializer`

The initializer installs these named indexes when it initializes a database. The live project database inspected for this submission currently contains 17 explicit named indexes; six indexes introduced in the latest source are not yet present in that on-disk file. The next normal application startup creates the missing indexes through `CREATE INDEX IF NOT EXISTS`. The original file was left unchanged during documentation and regression testing.

| Index | Table/columns | Purpose |
|---|---|---|
| `idx_fines_payment_status` | `fines(payment_status)` | Fine status filters. |
| `idx_fine_payments_fine` | `fine_payments(fine_id)` | Payment history lookup. |
| `idx_books_title` | `books(title)` | Catalogue title searches/sorts. |
| `idx_books_authors` | `books(authors)` | Author searches. |
| `idx_books_isbn` | `books(isbn)` | ISBN lookup. |
| `idx_books_isbn13` | `books(isbn13)` | ISBN-13 lookup. |
| `idx_books_unique_isbn` | Partial unique `books(isbn)` | Unique nonempty ISBN. |
| `idx_books_unique_isbn13` | Partial unique `books(isbn13)` | Unique nonempty ISBN-13. |
| `idx_books_publisher` | `books(publisher)` | Publisher search. |
| `idx_members_name` | `members(name)` | Member-name search. |
| `idx_members_department` | `members(department)` | Department search. |
| `idx_members_status_name` | `members(status, name)` | Status/name filtering. |
| `idx_members_registration` | `members(registration_date)` | Registration-date reports. |
| `idx_issued_book` | `issued_books(book_id)` | Loan lookups by book. |
| `idx_issued_member` | `issued_books(member_id)` | Member history. |
| `idx_issued_status` | `issued_books(status)` | Current/returned loan filtering. |
| `idx_issued_issue_date` | `issued_books(issue_date)` | Issue-date reports. |
| `idx_issued_return_date` | `issued_books(return_date)` | Return-date reports. |
| `idx_issued_due_date` | `issued_books(due_date)` | Due/overdue filtering. |
| `idx_fines_payment_date` | `fines(payment_date)` | Fine date reports. |
| `idx_fine_payments_date` | `fine_payments(payment_date)` | Payment date reports. |
| `idx_issued_active_member_book` | Partial unique `(member_id, book_id)` for active states | Prevent duplicate active loans. |
| `idx_activity_created` | `activity_logs(created_at)` | Activity time ordering. |

SQLite also creates internal autoindexes for primary keys and table-level unique constraints.

## 8. Dataset documentation

### Source and contents

The source is the [Goodreads Books dataset on Kaggle](https://www.kaggle.com/datasets/jealousleopard/goodreadsbooks). Kaggle lists it as **CC0: Public Domain**. The creator notes that the records were collected through the Goodreads API and asks downstream users to review the Goodreads API terms. See [the dataset attribution note](../DATASET_ATTRIBUTION.md) for the source and caveat. The project CSV header contains: `bookID`, `title`, `authors`, `average_rating`, `isbn`, `isbn13`, `language_code`, `num_pages`, `ratings_count`, `text_reviews_count`, `publication_date`, and `publisher`.

### Import and cleaning behavior

`CsvParser` parses quoted CSV records, including commas and newlines inside quoted fields. `DatasetImporter`:

1. Opens the file as UTF-8 and checks for required headers.
2. Recognizes the source's optional `num_pages` header even when its whitespace varies.
3. Applies a targeted repair to the known author field shape when a row has one extra unquoted comma.
4. Skips rows with the wrong resulting field count, empty title, empty ISBN-13, or a non-integer `bookID`.
5. Converts blank optional metadata to SQL `NULL`; invalid optional numeric fields are stored as `NULL`.
6. Uses `PreparedStatement` and one database transaction for catalogue insertion.
7. Uses `INSERT OR IGNORE`; primary-key and partial ISBN uniqueness rules make duplicates count as skipped.
8. Writes an import summary to `activity_logs`.

### Result and interpretation

The regression suite imported **11,127 rows** from the provided CSV into a clean database. The live catalogue has 11,127 book titles and 11,127 distinct nonempty ISBN-13 values. Imported rows receive initial `total_copies = 1` and `available_copies = 1` from the application insert statement. Those fields are library inventory values in this application, not quantities asserted by Goodreads. Administrators should reconcile them with actual holdings.

The source is a public book catalogue dataset. It does **not** contain this application's actual members, transactions, fines, payments, administrator credentials, or library activity. Those are separate local application data.

## 9. Methodology and implementation

1. **Schema initialization:** `Main` calls `DatabaseInitializer.initialize()` before displaying the login window. `ImportDataset` also initializes the schema before import.
2. **Authentication:** administrator passwords are accepted in `char[]`, salted with a random 16-byte salt, derived using PBKDF2-HMAC-SHA-256 with 120,000 iterations and a 256-bit key, and stored as an encoded string. Verification uses constant-time digest comparison.
3. **Persistence:** DAO methods open JDBC connections through `DBConnection`, bind values with prepared statements, and close resources with try-with-resources.
4. **Circulation:** issue/return changes use SQL transactions. Conditional stock updates and unique constraints help handle concurrent attempts.
5. **Fines:** return-time fine amount is finalized using the setting at that time. Payment events are stored separately and amounts are represented in paise.
6. **Presentation:** list views request a single page from a DAO and perform longer operations using Swing workers.
7. **Reporting:** report filters are bound as parameters; CSV export writes all rows matching the filter, not only the current screen page.
8. **Verification:** integration tests use temporary database files and compare the source database snapshot before and after the test run.

## 10. Module descriptions

- **Authentication:** `LoginFrame`, `AdminDAO`, `PasswordUtils`. Handles first administrator creation, login, and show/hide password.
- **Dashboard:** `DashboardFrame`, `DashboardDAO`. Provides sidebar/card navigation, logged-in username, dynamic metrics, current date, and recent activity.
- **Books:** `BookManagementPanel`, `BookDAO`, `Book`. Supports catalogue search, pages of 50, CRUD, and copy counts.
- **Members:** `MemberManagementPanel`, `MemberDAO`, `Member`. Supports member registration, generated IDs, validation, active status, and borrowing history.
- **Issue:** `IssueBookPanel`, `LibraryService`, `TransactionDAO`, `Transaction`. Checks member status, stock, and duplicate loans, then creates the due-dated transaction.
- **Return:** `ReturnBookPanel`, `TransactionDAO`, `FineService`. Records return, restores stock, and finalizes any late fine in a transaction.
- **Fine/payment:** `FineManagementPanel`, `FineDAO`, `FineService`, `Fine`. Supports balance search, payment status, payment history, and fine-rate configuration.
- **Reports/export:** `ReportsPanel`, `ReportDAO`, `ReportService`, `CSVExporter`. Provides 13 report types, filters, 50-row pages, and complete-result CSV export.
- **Dataset:** `ImportDataset`, `DatasetImporter`, `CsvParser`. Imports catalogue metadata on explicit request.

## 11. Testing and results

The repeatable runner is `test/run-tests.ps1`. It builds the application and compiles the test harness into a temporary folder. When the local library database and dataset are present, it checks their snapshot before and after the integration run. A clean checkout instead uses the small fictional fixture and disposable SQLite databases. The test does not write test records into the live database.

The latest recorded integration run completed successfully with these checks:

- original database snapshot and operational counts unchanged;
- dataset import and idempotent re-import (the local dataset contains 11,127 rows);
- database initialization, password hashing/login, dashboard, book, and member operations;
- issue/return inventory, fines/payments, reports, CSV export, and reconnect persistence;
- constraints, rollback, duplicate handling, and foreign-key integrity.

The initial `javac -Xlint:all` review found 43 warnings: 37 serialization warnings on Swing UI classes and six constructor `this-escape` warnings. The UI classes are not persisted by the application, so their serialization warnings are explicitly suppressed only on those view classes; classes that are only constructed and used internally are marked `final`, removing the constructor-escape warnings without changing their behavior. A subsequent `javac -Xlint:all` compile completed successfully with **zero warnings**. Run the same command after future source changes to recheck this result.

The login, dashboard, and all seven dashboard modules were captured from the actual Swing application using a disposable database populated only with fictional example data. The screenshots are under [`screenshots/`](../screenshots/). The desktop test verifies real login, dashboard navigation, and report filter initialization; it is not run in headless CI. Use [the manual UI checklist](MANUAL_UI_CHECKLIST.md) for additional display-size and interaction checks.

### Verify the database read-only

With Python 3 available:

```powershell
@'
import sqlite3
db = sqlite3.connect("file:database/library.db?mode=ro", uri=True)
print("integrity:", db.execute("PRAGMA integrity_check").fetchone()[0])
print("book titles:", db.execute("SELECT COUNT(*) FROM books").fetchone()[0])
print("inventory violations:", db.execute(
    "SELECT COUNT(*) FROM books WHERE available_copies < 0 OR available_copies > total_copies"
).fetchone()[0])
print("foreign-key violations:", len(db.execute("PRAGMA foreign_key_check").fetchall()))
'@ | python -
```

This check is read-only. Do not run destructive tests against the original database.

## 12. Advantages

- One searchable store instead of disconnected operational lists.
- Loan, inventory, and payment updates can be grouped atomically.
- Foreign keys and database checks help preserve referential/inventory consistency.
- Page-based searches support a large catalogue without creating an 11,127-row table model.
- Reports and activity logs improve visibility into operational history.
- The architecture separates UI, business services, persistence, and models for easier learning.

## 13. Applications

- Demonstration of a small college, departmental, or community library workflow.
- Java Swing/JDBC/SQLite academic project.
- Reference example for CSV import, transactional updates, and paginated desktop data views.

The implementation is a local mini-project and should be evaluated against the deployment and privacy needs of any real institution before operational use.

## 14. Limitations

- No client/server synchronization, concurrent remote users, or branch management.
- Single administrator privilege level; no granular roles or password-reset process.
- No built-in backup/restore workflow.
- No barcode reader, email reminders, printing workflow, or PDF output.
- Some source-data encodings and metadata inaccuracies may remain as supplied.
- Full lint reports Swing serialization and constructor `this-escape` warnings; these are not treated as functional test failures.
- Manual visual checks remain necessary for screens not visually inspected.

## 15. Future scope

- Add a guided backup/restore workflow and documented database migration versions.
- Add roles, password changes, and account recovery with a secure administrative process.
- Add optional barcode/ISBN scanning and printable receipts.
- Add reminders and configurable notification channels.
- Add accessibility, keyboard-navigation, and automated GUI tests.
- Add PDF output and chart-based analytics if required.
- Assess a server-backed database only when multi-user network access is required.

## 16. Conclusion

The project brings catalogue, members, circulation, fines, payment history, and reporting into one Java desktop application. SQLite and JDBC provide local persistence, while transactions, constraints, and prepared statements support data integrity. The Goodreads CSV supplies book metadata only. Repeatable tests validate core operations against disposable databases while protecting the existing catalogue. A manual screen-by-screen review and operational backup plan remain important before any real-world deployment.

## 17. References

1. Kaggle, [Goodreads-books dataset](https://www.kaggle.com/datasets/jealousleopard/goodreadsbooks), accessed for the source catalogue file.
2. Oracle, [Java SE documentation](https://docs.oracle.com/en/java/).
3. Oracle, [Java Swing tutorial](https://docs.oracle.com/javase/tutorial/uiswing/).
4. Oracle, [JDBC basics](https://docs.oracle.com/javase/tutorial/jdbc/basics/).
5. SQLite, [SQLite documentation](https://www.sqlite.org/docs.html).
6. Xerial, [SQLite JDBC project](https://github.com/xerial/sqlite-jdbc).
7. OWASP, [Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html).
8. OWASP, [CSV Injection](https://owasp.org/www-community/attacks/CSV_Injection).
