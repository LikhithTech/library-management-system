# Viva Questions and Answers

Short, simple answers for project presentation. The implementation details below refer to this repository; they are not claims about features that are not present.

## Java fundamentals and object-oriented programming

1. **What is Java?**<br>
   Java is a high-level, object-oriented programming language that runs on a Java Virtual Machine.

2. **What is the JVM?**<br>
   The Java Virtual Machine executes Java bytecode and provides a runtime environment.

3. **What is a class?**<br>
   A class defines the data and behavior used to create objects.

4. **What is an object?**<br>
   An object is a runtime instance of a class.

5. **What is encapsulation?**<br>
   Encapsulation keeps implementation details inside a class and exposes controlled operations.

6. **What is inheritance?**<br>
   Inheritance allows a class to reuse or extend behavior from a parent class. Swing panels inherit from classes such as `JPanel`.

7. **What is polymorphism?**<br>
   Polymorphism allows a common type to have different implementations, such as overriding a table-model method.

8. **What is abstraction?**<br>
   Abstraction presents the useful operations while hiding lower-level implementation details.

9. **What is a Java record?**<br>
   A record is a concise class form for data carriers. This project uses records for `Book`, `Member`, `Transaction`, and `Fine`.

10. **Why are some classes `final`?**<br>
    `final` prevents subclassing where the class is intended to be a fixed utility or implementation.

11. **What is a package?**<br>
    A package groups related classes and helps organize names, such as `dao`, `models`, and `views`.

12. **What is exception handling?**<br>
    `try`, `catch`, and `finally` handle failures and allow cleanup; try-with-resources closes JDBC resources automatically.

## Swing and user interface

13. **What is Java Swing?**<br>
    Swing is Java's GUI toolkit for windows, buttons, tables, dialogs, and other desktop components.

14. **What is a `JFrame`?**<br>
    It is a top-level application window.

15. **What is a `JPanel`?**<br>
    It is a container used to group and lay out related interface components.

16. **Why use layout managers?**<br>
    They position and resize components more reliably than hard-coded coordinates.

17. **What is `CardLayout` used for here?**<br>
    It switches the dashboard's central area between feature panels while keeping the sidebar.

18. **What is a `JTable`?**<br>
    It presents rows and columns, such as books, members, loans, or report results.

19. **How does the app avoid putting all 11,127 titles in a table at once?**<br>
    The book screen requests one page of 50 rows from the DAO and loads further pages on demand.

20. **What is the Swing Event Dispatch Thread (EDT)?**<br>
    It is the thread that handles Swing events and paints the interface.

21. **Why should a database query not block the EDT?**<br>
    A slow query on the EDT makes the window stop responding until that query finishes.

22. **What does `SwingWorker` do?**<br>
    It performs longer work in a background thread and returns results to the EDT for UI updates.

23. **What does show/hide password do?**<br>
    It temporarily changes the password field's echo character so an administrator can inspect input.

24. **What should be visually checked before submission?**<br>
    Window resizing, readable forms/tables, navigation selection, dialogs, and loading/empty states on the intended screen sizes.

## JDBC, SQLite, and SQL

25. **What is JDBC?**<br>
    Java Database Connectivity is the standard Java API for connecting to relational databases.

26. **Which database does this project use?**<br>
    SQLite, stored in the local `database/library.db` file by default.

27. **What is a JDBC driver?**<br>
    It translates JDBC operations into database-specific operations. This project includes the SQLite JDBC driver JAR.

28. **What is a primary key?**<br>
    A column or group of columns that uniquely identifies a table row.

29. **What is a foreign key?**<br>
    A constraint connecting a row to a valid row in another table.

30. **Why enable SQLite foreign keys on each connection?**<br>
    SQLite foreign-key enforcement is connection-specific; enabling it ensures that connection enforces references.

31. **What is `PreparedStatement`?**<br>
    It is a parameterized SQL statement. Values are bound separately from SQL text, which helps prevent SQL injection and handles data safely.

32. **What is a database transaction?**<br>
    It groups statements so they commit together or can be rolled back together.

33. **What is rollback?**<br>
    Rollback cancels uncommitted changes when a grouped operation fails.

34. **What is an index?**<br>
    An index helps the database find or order rows more efficiently, at the cost of additional storage and write work.

35. **What is a unique constraint?**<br>
    It prevents duplicate values for a key or indexed value.

36. **What is a partial unique index in this project?**<br>
    It enforces uniqueness only for rows matching a condition; the active-loan index applies to loans whose status is `ISSUE` or `OVERDUE`.

37. **What is `INSERT OR IGNORE` used for in the importer?**<br>
    It skips catalogue records that conflict with an existing primary or unique key rather than replacing the existing row.

38. **What does try-with-resources do?**<br>
    It closes resources such as connections, statements, and result sets automatically.

39. **Why is SQLite suitable for this mini-project?**<br>
    It is embedded, file-based, and does not require a separate database server for one local desktop user.

## Security and integrity

40. **Are administrator passwords stored as plain text?**<br>
    No. They are stored as PBKDF2-HMAC-SHA-256 encoded hashes with a unique random salt.

41. **What is a salt?**<br>
    A random value stored with the password hash so identical passwords do not produce identical stored hashes.

42. **Why use PBKDF2?**<br>
    It repeatedly derives a key from the password and salt, making password guessing more costly than a fast plain hash.

43. **What is a password hash iteration count?**<br>
    It is the number of derivation rounds. The current implementation uses 120,000 iterations.

44. **Why use `char[]` for passwords?**<br>
    A character array can be cleared after use, unlike an immutable `String`.

45. **How does the system stop an overpayment?**<br>
    The fine DAO validates a positive amount and checks it against the outstanding amount within the payment workflow.

46. **How are duplicate payments guarded against?**<br>
    Payment references and request keys are unique; the service checks the request key to make retries idempotent.

47. **How does the system prevent negative book availability?**<br>
    The issue update only decrements when `available_copies > 0`, and schema checks require a non-negative count.

48. **How does the system avoid duplicate active borrowing?**<br>
    It checks in the DAO and has a partial unique index on active `(member_id, book_id)` loans.

49. **How does CSV export reduce formula injection risk?**<br>
    It prefixes formula-like cell content and quotes values containing commas, quotes, or line breaks.

50. **Why ignore the SQLite database file in Git?**<br>
    A local database may contain administrator credentials or personal member data, so it should not be published casually.

## Project implementation

51. **What is DAO architecture?**<br>
    A Data Access Object isolates SQL and persistence operations from the user-interface code.

52. **What are the main database tables?**<br>
    `admin`, `books`, `members`, `issued_books`, `fines`, `fine_payments`, `activity_logs`, and `library_settings`.

53. **What is the difference between a book title and a book copy?**<br>
    A catalogue row describes a title; its total and available copy fields represent the application's local physical-inventory counts.

54. **What happens when a book is issued?**<br>
    A transaction checks stock and member status, decrements availability, inserts the loan and activity record, then commits.

55. **What happens when a book is returned?**<br>
    A transaction marks the loan returned, restores one copy, optionally stores a late fine, and logs the activity.

56. **How is the due date calculated?**<br>
    The configured `borrowing_period_days` setting is added to the current date; the initial setting is 14.

57. **How is a fine calculated?**<br>
    The return workflow uses overdue days and the configured daily rate, initially ₹5 per day, then finalizes the amount for that return.

58. **What happens if the fine rate later changes?**<br>
    The setting affects later calculations; already finalized fine amounts remain stored.

59. **Why does `fine_payments` exist separately from `fines`?**<br>
    It records each partial or full payment as its own event, so payment history is retained.

60. **Does the Kaggle dataset contain member or loan data?**<br>
    No. It supplies Goodreads book metadata only; members and circulation are local application records.

61. **How many titles were imported in the clean dataset test?**<br>
    11,127. This is a catalogue-row count, not a count of physical copies.

62. **What does the CSV importer do with malformed records?**<br>
    It handles quoted fields, applies one targeted repair for an extra author comma, and skips rows that remain malformed or lack required identifiers.

63. **Why are ISBN fields text?**<br>
    An ISBN is an identifier, not a number for arithmetic; text preserves leading zeros and exact characters.

64. **What report types are available?**<br>
    Thirteen types include catalogue, available, current, returned, overdue, member, borrowing history, fine, payment, most-borrowed, and activity reports.

65. **Does CSV export only export the visible page?**<br>
    No. It writes every record matching the active report filters.

66. **What is recorded in `activity_logs`?**<br>
    Operational events such as imports, catalogue/member changes, issuing/returning, fine/payment or settings changes, and successful report exports.

## Testing and debugging

67. **How are automated tests launched?**<br>
    Run `.\test\run-tests.ps1` in PowerShell from the project directory.

68. **Do tests operate destructively on the live database?**<br>
    The integration suite uses disposable database copies and compares the original database snapshot before and after.

69. **What is database integrity checking?**<br>
    SQLite's `PRAGMA integrity_check` checks structural consistency; `PRAGMA foreign_key_check` reports invalid references.

70. **What is a useful manual issue/return test?**<br>
    Use a disposable database, add a member and a copy, issue it, return it after its due date in a controlled test, and verify inventory and the fine.

71. **What did the full Java lint review find?**<br>
    The first `-Xlint:all` review found Swing serialization and constructor-escape warnings. The UI classes are not serialized in the application, and internal Swing views are final; the reviewed code now compiles with zero `-Xlint:all` warnings.

72. **Which compile command is used by the project helper?**<br>
    `.\build.ps1`, which compiles all Java sources using the bundled `lib` classpath into `bin`.
