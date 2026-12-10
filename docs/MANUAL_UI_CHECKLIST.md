# Manual UI Verification Checklist

Automated database tests do not prove that the visual layout is correct on every monitor. Phase 11 visually inspected only the login and initial-administrator setup screens. Complete this checklist on the target presentation machine and record the Java version, display resolution, and outcome.

## Safe setup

- [ ] Use a disposable SQLite database path, not `database/library.db`.
- [ ] Import the catalogue to that disposable database if book selection is needed.
- [ ] Use fictional member details and presentation-only credentials.
- [ ] Keep any demonstration export inside the disposable demo folder.

Example launch:

```powershell
$demoDirectory = Join-Path $env:TEMP "LibraryManagementUiCheck"
New-Item -ItemType Directory -Force -Path $demoDirectory | Out-Null
java "-Dlibrary.db.path=$(Join-Path $demoDirectory 'ui.db')" -cp "bin;lib\*" Main
```

## Login and dashboard

- [ ] Login controls, show-password toggle, validation, and initial-admin dialog fit without clipping.
- [ ] Try invalid credentials and confirm the message is clear and no password is exposed.
- [ ] Confirm the logged-in username appears in the dashboard.
- [ ] Check the sidebar selection state while navigating and confirm Logout returns to login.
- [ ] Confirm statistics and recent activity display sensible empty and non-empty states.
- [ ] Resize the window and check cards, text, table columns, and sidebar do not overlap.

## Feature panels

- [ ] **Books:** search, pagination, add/edit/delete confirmation, ISBN text handling, and empty search state.
- [ ] **Members:** add/edit, invalid email/phone messages, activate/deactivate confirmation, borrowing history, and long-name layout.
- [ ] **Issue:** selection dialogs, unavailable-copy and inactive-member messages, confirmation, and post-issue refresh.
- [ ] **Return:** selected transaction details, early/on-time/late return messaging, duplicate-return rejection, and inventory refresh.
- [ ] **Fines:** paid/unpaid/partial filters, positive partial payment, overpayment rejection, confirmation, and payment history.
- [ ] **Reports:** report selection, filters, pagination, empty-state message, and summary metric.
- [ ] **CSV export:** cancel the file chooser, export to a demo path, test a filename with spaces, and verify UTF-8/special characters.

## Display and interaction checks

- [ ] Inspect at the expected laptop resolution and one larger desktop resolution if available.
- [ ] Tab through form controls and verify focus order is usable.
- [ ] Verify dialogs remain centered and can be dismissed safely.
- [ ] Verify background operations show appropriate progress/disabled states and the window remains responsive.
- [ ] Check long tables can scroll horizontally/vertically and headings remain readable.
- [ ] Check the selected navigation item remains distinguishable when hovered.

## Evidence and privacy

- [ ] Record only the checks actually performed; do not claim uninspected screens passed.
- [ ] Do not include real credentials, real member contact details, or a live database in screenshots.
- [ ] Store any allowed screenshots in a private location unless they have been reviewed for personal data.
