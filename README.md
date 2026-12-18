# KYC flat-file import

The backend reads a UTF-8 pipe-delimited KYC file at startup and every five minutes. The default path is `~/Documents/Test.txt`; set `KYC_FILE_PATH` to use another path (`CSV_PATH` remains a legacy fallback). There is no column-name header. The first line must be an `H` record; subsequent lines must be `D` records with exactly 161 fields including the record identifier. The importer preserves empty fields, including trailing empty fields. It maps D fields 3, 4 and 5 to first name, last name and date of birth, respectively, and saves the complete ordered H and D fields with each imported record. The default date format is `yyyy-MM-dd`; `CSV_DATE_FORMAT` accepts a Java date pattern such as `uuuu-MM-dd`.

Valid D records are stored in PostgreSQL as unassigned KYC records. A case is created when a user assigns a record to a Mutual Fund Representative. Invalid lines are reported and left in place for correction; valid lines are committed individually. If every line succeeds, the file is moved to a sibling `Done` folder with a unique suffix. A subsequent file may create new records for the same person. Retries identify each record using the file identity and line number, so preserve line positions while correcting an unarchived file. Write a complete file to a temporary path and rename it into place to prevent reading a partial file. The file metadata is preserved as supplied, without interpreting or validating the meaning of individual H fields.

## Setup

1. Start PostgreSQL and create the `case_import` database. Set `DB_USER`, `DB_PASSWORD`, and optionally `DB_URL`.
2. Back up existing data and run `psql -h localhost -p 5432 -U postgres -d case_import -v ON_ERROR_STOP=1 -f backend/sql/setup-database.sql` from the project root. For an existing installation that already has the KYC record table, apply [the flat-file migration](backend/sql/add-kyc-flat-file-fields.sql).
3. Set `APP_ADMIN_USER` and `APP_ADMIN_PASSWORD` for the first backend startup, then run `cd backend && mvn spring-boot:run`.
4. Run `cd frontend && npm install && npm run dev`, then open the printed URL.

The backend supports `CSV_POLL_MS` to change the polling interval. Import errors are shown for manual imports and logged for scheduled imports.

## Login and users

Set `APP_ADMIN_USER` and `APP_ADMIN_PASSWORD` on the first backend startup to create an administrator. Existing accounts are not changed by these variables. The administrator can create individual user accounts in the app; all users currently have access to all cases and imports. Passwords are stored as BCrypt hashes. There is currently no password reset or change screen.

Existing databases created before case status was added need the one-time [status migration](backend/sql/add-case-status.sql) before the updated backend starts. CSV cases default to `NEW` and newly created API cases default to `Open-Draft`; reimporting a matching case preserves its status.

## Case event API

Apply [the event migration](backend/sql/add-event-fields.sql) to an existing database. Set `EVENT_API_KEY` to a long random secret before starting the backend; when absent the endpoint rejects requests. Send `POST /api/events/cases` with `X-API-Key` and JSON containing top-level `assigned_username` and `client.client_id`, `client.first_name`, and `client.last_name`. The username must exist. The entire event is stored in `event_payload`; its `case_metadata.status` is retained as data but does not override the application's approval status. A repeat client ID updates an open (`NEW` or `Open-Draft`) case while preserving its UUID and creation time. Repeat events for approved or unapproved cases return HTTP 409 and leave the case unchanged. CSV cases and event cases use separate matching rules. Date of birth is optional for event cases. Use HTTPS and securely exchange the API key before allowing network access. Assigned users cannot be deleted until their cases are reassigned.

## French translations

French interface wording is configured in [frontend/src/locales/fr-CA.json](frontend/src/locales/fr-CA.json). Each entry maps the exact English text used by the application to its French equivalent. Update a value to change the displayed French wording; keep the English key unchanged. Text with no entry falls back to English. Vite reloads edits during development; rebuild and redeploy the frontend to use changes in a production build. User-entered data and untranslated server messages are not automatically translated.

## Case history

Run [the case audit migration](backend/sql/add-case-audit.sql) for each database before using the history feature. Case creation, changes to case data, approval, and reassignment are recorded in the same database transaction as the case change. API events are attributed to the system integration, scheduled CSV imports to the CSV system, and interactive actions to the signed-in username. The case details page shows the latest 200 entries. History begins when the migration is installed; earlier actions cannot be reconstructed. The audit records use the same database and are not a tamper-proof or independently retained compliance log.

API cases in `Open-Draft` move to `Pending Review` after five minutes without a recorded case change. The SLA job checks every 30 seconds by default (`app.sla.poll-ms`) while the backend is running, so execution can be later than five minutes if the server is unavailable or busy. Case creation, assignment changes, status changes and changed event data count as activity; opening a case or resending an identical event does not. The audit records the transition as performed by System. `Pending Review` cases can be reviewed by their assigned user and updated by an event. CSV-created cases are not included.

For Pending Review cases, the review assignment supports Approve or Reject. Rejection requires one or more free-text return reasons; comments are optional for either decision. Reasons, comments, reviewer and review time are stored in `case_review` (install `backend/sql/add-case-review.sql` before starting this version). Approval of a non-KYC case moves it to Pending-Deficiency in the Compliance Approval workbasket; approval of a KYC case remains final; initial review rejection returns a non-KYC case to its original assignee with Open-Need Info status; KYC rejection remains final; the case audit separately records the status transition and actor. Existing UNAPPROVED cases remain finalized.

## Daily case export

Set `CASE_EXPORT_DIRECTORY` to a folder accessible to the downstream system to enable daily exports. At 00:05 the backend writes `cases-YYYY-MM-DD.csv` for CBC cases created on the previous calendar day. KYC cases are excluded. The default time zone is `America/Toronto`; use `CASE_EXPORT_ZONE` and the six-field Spring cron expression `CASE_EXPORT_CRON` to change these settings. The backend must be running at the scheduled time.

The UTF-8 file contains `CaseUUID,CaseNumber,FirstName,LastName,DOB,ClientID,AssignedUsername,Status,CreatedAt`, with UTC timestamps and current values at export time. An empty day produces a header-only file. Restrict access to the folder because it contains personal information. The filesystem must support hard links; downstream should read only `.csv` files. Existing files are not overwritten. Multiple instances should share the folder, and moving a file before a repeat run can cause a duplicate.

Missed or failed exports are not automatically retried or backfilled; check the backend logs and arrange recovery.

## Case creation email

To enable notifications, first run [the email outbox migration](backend/sql/add-case-email-outbox.sql) against the case database, then configure the backend environment and restart it:

```sh
export CASE_EMAIL_ENABLED=true
export CASE_EMAIL_TO=recipient@example.com
export CASE_EMAIL_FROM=sender@example.com
export SMTP_HOST=smtp.example.com
export SMTP_PORT=587
export SMTP_USERNAME=your-smtp-username
export SMTP_PASSWORD=your-smtp-password
```

Use the SMTP provider's actual settings and credentials. `SMTP_AUTH` and `SMTP_STARTTLS` default to `true`. Set `CASE_EMAIL_POLL_MS` to change the default 30-second retry interval. Email delivery is disabled by default. After the migration is installed, new CBC and KYC cases are queued; existing cases and updates are not. Each email contains the case number, without names or other personal details. The queue is processed only while the backend is running, one message per polling interval. Failed sends remain queued and retry; an outage after SMTP accepts a message but before its status is saved can cause a duplicate. Installing the migration while email is disabled still queues new cases for delivery when enabled. Protect SMTP credentials and the mail transport.

Mutual Fund Representatives are classified as FP or FA. FP representatives select a region from those onboarded in User onboarding.

Run [the Compliance Approval workbasket migration](backend/sql/add-compliance-workbasket.sql) before starting this version. Compliance Officers can use Get Next Work to open the oldest Pending-Deficiency case in the Compliance Approval workbasket. Get Next Work atomically assigns the case to the officer and removes it from the workbasket. Only the assigned user can perform case actions; other signed-in users can view the case. Team transfers are disabled under this rule.

A Compliance Officer can approve or reject a non-KYC case in the Compliance Approval workbasket. Either decision records the officer and optional comments, sets the status to Resolved-Completed, and clears its user and workbasket assignments. Resolved cases cannot be changed.

Run [the original assignee migration](backend/sql/add-original-case-assignee.sql) before using initial review returns. The original assignee is captured for newly created API cases. Existing cases are backfilled from creation audit entries when available; rejection is blocked if the original user cannot be established or no longer exists. Open-Need Info cases accept event updates but do not yet have a resubmit action.

New case attachments are stored as Base64-encoded files in `~/Documents/CaseAttachments` by default; set `ATTACHMENTS_DIRECTORY` to change this location. PostgreSQL stores the case link and file metadata. Run [the attachment migration](backend/sql/add-case-attachments.sql), then [the Base64 file migration](backend/sql/add-attachment-base64-files.sql), before starting the backend. Previously uploaded attachments remain in PostgreSQL and can still be downloaded. Back up both the database and attachment folder, restrict access to the folder, and share it between backend instances. Authenticated users with case access can upload files up to 10 MB each by selecting or dropping them in the case details; uploads are recorded in case history. Finalized cases allow downloads but not new uploads. New uploads are scanned with ClamAV before storage; infected files and scanner errors are rejected. Previously uploaded attachments have not been scanned automatically.

Pulse notes are stored with their case and show the author and time to other signed-in users. Run [the Pulse migration](backend/sql/add-case-pulse.sql) before starting the backend. Users can add notes to open cases; finalized cases retain their notes as read-only. Adding a note records an entry in case history and counts as case activity for the inactivity SLA.

Browser sessions use HttpOnly, SameSite=Lax cookies and a 30-minute inactivity timeout. When deploying behind HTTPS, set `SESSION_COOKIE_SECURE=true` and configure the reverse proxy to preserve HTTPS. These settings do not replace case-level authorization: the current prototype allows any authenticated user to access case records by ID and needs a defined authorization policy before production use.

Attachment scanning requires a running ClamAV `clamd` service with current signatures and TCP INSTREAM enabled (defaults to `127.0.0.1:3310`; configure `CLAMAV_HOST`, `CLAMAV_PORT`, and `CLAMAV_TIMEOUT_MS` as needed). Set clamd StreamMaxLength to at least 10 MB, keep its signature database current using freshclam, and use a private trusted network: clamd TCP is not encrypted or authenticated. The application rejects uploads while the scanner is unreachable or returns an error. Scanning reduces risk but cannot guarantee a file is safe.

Unassigned NEW KYC cases can be assigned to the signed-in user with **Assign to me** in case details. Assignment is atomic; once assigned, only that user can perform case actions.

## KYC record assignment

Run [the KYC record migration](backend/sql/add-kyc-import-records.sql) on an existing database before starting this version. Imported records await assignment under **KYC**, available to Regional Managers/Branch Managers and Administrators. Select up to 50 records on a page and assign them to a Mutual Fund Representative to create cases in their worklist. Create representative users in user administration first. Batch assignment is atomic. The assignment and case creation occur in one transaction. Existing KYC cases remain unchanged. A subsequent file creates new records even when names and dates of birth match earlier records.

## User contact and MFR details

Run [the user contact migration](backend/sql/add-user-contact-and-mfr.sql) and [the region catalogue migration](backend/sql/add-mfr-regions.sql), and [the FA transit migration](backend/sql/add-mfr-transit.sql), and [the FP user regions migration](backend/sql/add-mfr-user-regions.sql) before starting this version on an existing database. User onboarding and administration allow an email address for any user. Mutual Fund Representatives are marked FP or FA and can be given an MFR code. Administrators can onboard region names in User onboarding; FP users select one of those regions; FA users enter a transit. Existing RD/BCO coverage remains stored but is no longer used in the forms; existing representatives need an FP/FA selection when edited. Admin assistant selections remain available.

Administrators can link an Admin Assistant to multiple FP-classified Mutual Fund Representatives during onboarding or editing. The selector shows the representative username and MFR code when available; these are the same links maintained from the representative profile.

Regional Manager/Branch Manager users have an RM or BCO classification: RM users have one or more regions, and BCO users have one or more transits. Run [the manager coverage migration](backend/sql/add-manager-coverage.sql) on existing databases. Existing accounts need a classification when edited.

For each BCO transit, administrators can record whether the manager should receive SOC cases. Run [the SOC preference migration](backend/sql/add-manager-soc-preference.sql) on existing databases. This stores the preference; SOC case routing is not yet implemented.

## User administration audit

Run [the user administration audit migration](backend/sql/add-user-administration-audit.sql) before starting this version. Administrators can use Tools → Audit to see who created, updated, or deleted users, when, and the corresponding user details or changes. Passwords and hashes are not recorded; a password update is indicated without its value. Audit records start when this migration and application version are installed and remain after a user is deleted. The audit uses the same database and is not a tamper-proof or independently retained compliance log.

Admin Assistants may have one or more regions, recorded in the existing manager coverage table, alongside their Financial Planner assignments.
