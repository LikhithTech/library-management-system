# Project Demonstration Guide

Use this walkthrough for a short live demonstration. The GUI is a local desktop application. Do not demonstrate by creating test members, loans, or payments in the original database.

## Prepare a disposable demonstration database

From the project directory in PowerShell:

```powershell
.\build.ps1
$demoDirectory = Join-Path $env:TEMP "LibraryManagementDemo"
New-Item -ItemType Directory -Force -Path $demoDirectory | Out-Null
$demoDatabase = Join-Path $demoDirectory "demo.db"
java "-Dlibrary.db.path=$demoDatabase" -cp "bin;lib\*" ImportDataset "dataset\books.csv"
java "-Dlibrary.db.path=$demoDatabase" -cp "bin;lib\*" Main
```

The separate path ensures demonstration activity does not alter `database/library.db`. The first import creates 11,127 catalogue rows and initializes default settings. Repeating the import skips existing catalogue entries. Keep the demo database private if you enter real-looking personal data; preferably use fictional test details.

> Fine-rate testing can use a separate disposable database and controlled dates/records. Do not change settings or add artificial overdue records to the original database.

## Demonstration steps

1. **Launch the application.**<br>
   Run the `Main` command above. Explain that startup initializes the SQLite schema and then shows the login page.

2. **Create an administrator account.**<br>
   Select **Create Initial Admin**, enter a presentation-only username and a strong demonstration password, confirm it, and submit. Do not reuse a real account password.

3. **Log in.**<br>
   Enter the new demo credentials. Explain that the database stores a salted PBKDF2 password hash, not the entered password.

4. **Explain dashboard statistics.**<br>
   Point out titles, total copies, available books, issued/returned books, members, overdue count, outstanding fines, current date, and recent activity. These are database-backed metrics, not fixed sample values.

5. **Search the catalogue.**<br>
   Open **Book Management** and search by title, author, ISBN, or publisher. Show paging and explain that the UI displays 50 rows per page rather than loading all titles at once.

6. **Add and edit a book.**<br>
   Add a clearly fictional or demonstration title with a unique test ISBN. Set total and available quantities consistently. Edit a field, refresh, then optionally remove the test title if no loans reference it. Use the confirmation prompt.

7. **Register a library member.**<br>
   Open **Member Management**, enter fictional name/contact details, and save. Show the generated member ID and active status.

8. **Issue a book.**<br>
   Open **Issue Book**, select the demo member and an available title, review the details and due date, then confirm. Explain that inventory decrement, loan creation, and activity logging are committed together.

9. **Return a book.**<br>
   Open **Return Book**, find the active transaction, review issue/due details, and confirm return. Explain that the return date and inventory restoration are transactional.

10. **Demonstrate fine calculation.**<br>
    Only if a late-return record exists in the isolated demo database, show overdue days and the finalized rate/amount. For a predictable late case, prepare a separate demo database with a controlled past due date before the presentation; do not modify the original database. The rate defaults to ₹5 per overdue day.

11. **Record a fine payment.**<br>
    In **Fine Management**, choose a fine with a positive outstanding balance. Show a partial payment and updated balance, then optionally pay the remaining balance. Explain that each payment has a unique reference and is kept in `fine_payments`.

12. **Generate a report.**<br>
    Open **Reports**, select a report type, and apply applicable date/search/status filters. Generate the report and show summary and pagination.

13. **Export CSV.**<br>
    Choose **Export complete CSV**, select a path under the demo directory, confirm overwrite only when appropriate, and verify the exported file. Explain that export includes all filtered rows, uses UTF-8, and protects spreadsheet formula-like values.

14. **Log out.**<br>
    Use **Logout** in the sidebar. Explain that the app returns to the login screen. Close the window when finished.

## Cleanup after the presentation

The demo file is under the current user's temporary directory. Close the application first. Remove only the resolved demonstration directory when you no longer need it:

```powershell
$demoDirectory = Join-Path $env:TEMP "LibraryManagementDemo"
if (Test-Path -LiteralPath $demoDirectory -PathType Container) {
    Remove-Item -LiteralPath $demoDirectory -Recurse -Force
}
```

This cleanup is optional. Verify the variable points exactly to the demo directory before running it. Do not redirect it to the project database or a user documents directory.
