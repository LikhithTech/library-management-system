# Local database directory

The application creates `library.db` here on first launch. That SQLite database can contain administrator password hashes, member contact information, circulation history, fines, payments, and activity logs. It is intentionally excluded from version control.

Do not commit the database, backups, SQLite journal/WAL/SHM files, or test data containing personal information. Use `.\test\run-tests.ps1 -UseFixture` for isolated tests.
