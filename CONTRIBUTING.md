# Contributing

Thank you for considering a contribution to the Library Management System.

## Before opening an issue

- Search existing issues for a duplicate.
- Include the application version, Java version, and a concise reproduction.
- For UI problems, include a screenshot only after removing real member details and other private information.
- Never attach `library.db`, database backups, passwords, password hashes, or access tokens.

## Before opening a pull request

1. Discuss large changes in an issue before investing in implementation.
2. Keep changes focused and follow the existing Java Swing, JDBC, SQLite, DAO, and service patterns.
3. Use prepared statements for SQL values and transactions for related database updates.
4. Add or update automated coverage using disposable databases and fictional data.
5. Run the clean-checkout test path:

   ```powershell
   .\build.ps1
   .\test\run-tests.ps1 -UseFixture
   ```

6. Describe behavior changes, tests run, and any remaining limitations in the pull request.

The graphical smoke tests require an interactive Windows desktop and are not a substitute for the repeatable integration tests.

## Pull request checklist

- [ ] The change is scoped and documented.
- [ ] Tests use a disposable database and do not alter a developer's real database.
- [ ] No credentials, private records, generated binaries, or machine-specific paths are included.
- [ ] Build and fixture-based integration tests pass.
- [ ] Any changed schema or user-facing behavior is explained.

Please contribute only work you are authorized to submit under the project's MIT license. Third-party code and data remain subject to their own licenses.
