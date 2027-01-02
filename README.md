# Healthcare Management System

Early-stage healthcare demo with an Angular frontend and Spring Boot backend.

**This project is not production-ready or HIPAA-compliant. Do not use real patient
data.** Previous descriptions of completed features and production readiness were
incorrect.

## Implemented

- Patient account registration with BCrypt password hashing.
- Single-use email verification for new patient accounts before sign-in.
- Login with a 15-minute bearer token.
- Password changes that require the current password and revoke all active tokens.
- Email password recovery with single-use, expiring links that revoke all active tokens.
- Authenticated account details and a patient-owned profile.
- Patient-managed synthetic allergy and condition history, visible only to the
  assigned doctor before an upcoming appointment.
- Patient-submitted allergy corrections or questions routed only to a doctor
  with active patient-granted access. Reports preserve the prior list; an
  explicit clinician confirmation saves the clinician-reviewed list and notifies
  the patient.
- Appointment-linked patient pre-visit intake with editable visit reasons,
  patient-provided updates, assigned-doctor review and audited access.
- Admin-invited doctor accounts and a doctor directory. New doctors verify their
  email and choose their own password before activation.
- Patient booking, rescheduling and cancellation, confirmed-visit rescheduling
  requests, rescheduling history, doctor confirmation, completion and no-show
  tracking, and appointment-scoped demo notes and prescriptions.
- Patient check-in from 30 minutes before through 30 minutes after a visit starts,
  with a doctor waiting room ordered by arrival and an in-progress visit state.
- Doctor-authored visit summaries and follow-up instructions for completed visits,
  with patient access, an optional follow-up-date reminder, and audited edits.
- Appointment-linked synthetic lab orders and results, visible to the patient and
  assigned doctor, with patient alerts and audited result publication/corrections.
- Patient acknowledgments of published lab results and clarification requests,
  with an assigned-doctor response queue, patient notifications and audited actions.
- Appointment-linked specialist referrals with patient status tracking, receiving
  doctor queues, direct booking of accepted referrals into specialist availability,
  linked appointment tracking through reschedules and cancellations, required
  completion summaries shared with the patient and referring doctor, and audited
  updates.
- Clinician-entered preventive-care items for screenings and vaccinations, with
  due dates, patient status tracking, notifications and audited updates. The app
  does not generate medical recommendations.
- Doctor-authored follow-up tasks for completed visits, with due-date reminders;
  patients can mark them complete or request help, and doctors can reopen them.
- Patient medication list with synthetic prescription refill requests; the
  prescribing doctor can approve or decline each request with a note.
- Patient-reported medication dose history, with taken or missed entries visible
  to the prescribing doctor. Entries are self-reported and provide no reminders
  or dose guidance; clinicians can review reports and send a patient-visible
  follow-up note.
- Patients can report whether they are still taking, stopped, or are unsure about
  a listed medication. The prescribing clinician confirms the status or requests
  follow-up; this does not change the prescription.
- Patient care overview with upcoming appointments, recent lab results and visit
  summaries, plus open tasks; doctors get a queue of tasks needing help or overdue.
- Patient health timeline combining recorded appointments, visit summaries, lab
  results, medication reconciliation, referrals, preventive-care items, and follow-up
  tasks. Clinicians can view it only through the patient's active, explicit history
  grant; clinician reads are audited. It is read-only and does not provide advice.
- Patients can review and filter successful doctor reads of their medical history
  and shared timeline, including the doctor and time, and revoke an active history
  grant from the activity view. This view does not cover other record access;
  FHIR share openings appear separately.
- Patients can export the filtered timeline as formula-safe CSV or use a
  print-friendly browser view, or download the available timeline as an audited
  FHIR R4 collection. Exports are available only for the patient's own account;
  the FHIR bundle is a limited mapping of this demo timeline, not a complete
  medical record or a production interoperability profile.
- Patients can create scoped FHIR R4 share links for selected timeline
  categories and date ranges, bound to a patient-selected recipient email.
  Recipients must sign in to an email-verified doctor account matching that
  address before opening a share. The email/account match does not establish
  professional licensure. Link secrets are shown once and stored only as
  SHA-256 hashes. Shares expire within 30 days, can be revoked, and successful
  accesses are timestamped and trigger a PHI-free in-app notification for the
  patient. Existing links without a designated recipient are revoked during
  migration. Revoking a link prevents future access but cannot recall data
  already downloaded.
- Doctor-managed weekly availability in an IANA time zone, date-specific time off, and a
  patient-facing list of open 30-minute slots.
- Time-off conflict review and in-app notices for affected patients.
- Configurable in-app and email appointment reminders for patients and doctors,
  24 hours and 1 hour before a scheduled or confirmed visit.
- Patient waitlists for occupied appointment slots, with sequential 15-minute
  booking offers when cancellation or rescheduling opens a slot.
- Verified patient reviews for completed appointments, admin moderation, and
  public doctor responses with audited edits and removals.
- Patient and doctor appointment lists can be filtered by status and local date
  range.
- Admin-managed demo invoices, in-app notifications and searchable audit events,
  including patient, appointment, medical-history and invoice reads; patients
  can grant and revoke time-limited doctor access to their history.
- Role-specific frontend for patients, doctors, and administrators.

All self-registered accounts have the `PATIENT` role. Full medical records,
real payment processing, and deployment manifests are not yet implemented.
Authentication rate limiting is an in-memory, per-instance
control; it resets on restart and does not coordinate multiple application
instances, so production deployments should use a shared rate-limit store and
trusted-proxy configuration. Email and password recovery require working SMTP
configuration.

## Backend setup

The backend requires Java 17+, Maven, and MySQL. Create an empty local database
named `healthcare_management`, and use a dedicated database account. Set these
environment variables before starting:

```bash
export DB_USERNAME='your-local-database-user'
export DB_PASSWORD='your-local-database-password'
export JWT_SECRET="$(openssl rand -base64 32)"
export INVITATION_OUTBOX_KEY='your-stable-base64-encoded-32-byte-key'
cd backend/healthcare-management-backend
mvn spring-boot:run
```

Keep the JWT secret stable across restarts if existing tokens need to remain valid.
Generate the invitation outbox key once with `openssl rand -base64 32`,
separately from the JWT secret; store it securely outside the database and
reuse the same Base64-encoded 32-byte value
across restarts and all application instances. Do not generate a new key on
every startup. The backend refuses to start without a valid key. A lost or
changed key prevents decryption of pending invitations; after correcting the
key, administrators must resend any invitations marked as failed. Drain pending
invitations before planned key rotation, stop all instances, then update the key
on all instances together. Do not store the key with database backups.
The default database URL can be overridden using `DB_URL`. Flyway creates and
versions the schema on startup; Hibernate validates it rather than changing it.
The database account needs permissions to create and alter tables and indexes,
create foreign keys, and read and write the Flyway history table.
Set `APP_FRONTEND_URL` to the frontend's origin in deployments; it configures
email links, CORS, and the allowed origin for refresh/logout requests. Refresh
cookies are secure by default. For local plain-HTTP development only, use
`AUTH_REFRESH_COOKIE_SECURE=false`.

### Existing demo databases

Back up the database and verify the backup before upgrading. For a database
created by earlier versions of this demo, stop all application instances,
check that its existing schema has not been customized, then opt in once:

```bash
export FLYWAY_BASELINE_EXISTING=true
mvn spring-boot:run
```

Flyway records baseline version 0, creates any missing demo tables and
upgrades the legacy notification enum without deleting rows, then adds
appointment reminders, waitlists and timed waitlist offers, lab-result
acknowledgments and follow-up requests, specialist referrals and appointment
links, preventive-care tracking, and recipient verification for patient FHIR
shares. The migration revokes all existing FHIR share links because their
recipients were not specified; patients must create replacement links. Remove
the environment variable after the upgrade. A nonempty database without Flyway
history is otherwise rejected. Do not baseline an unrelated or modified schema: `CREATE TABLE IF NOT EXISTS` does
not verify its existing constraints
or indexes, and Hibernate validation is not a complete schema audit. An
unsupported notification column stops migration and requires manual review.
MySQL DDL is not transactional; if a migration fails, restore the backup before
retrying rather than assuming it rolled back. This remains a demo, not a
production migration procedure.

The doctor reverification migration resets the verification status of **all**
existing doctor accounts because previous versions marked them verified without
checking email ownership. Doctors must request a verification email from Account
security or a rejected FHIR share, then follow the single-use link before opening
FHIR shares. Other doctor workflows and existing sessions remain available.
This requires working SMTP; email ownership does not verify licensure.
The doctor invitation migration leaves existing accounts active and does not
change their email-verification status.

For the demo administrator, set the following **before starting** the backend:

```bash
export APP_DEMO_ADMIN_ENABLED=true
export APP_DEMO_ADMIN_EMAIL='admin@example.com'
export APP_DEMO_ADMIN_PASSWORD='choose-a-unique-long-demo-password'
```

The account is created only if the email does not exist. Rebooting does not
change its existing password; an existing non-admin account causes startup to
fail. Disable bootstrap after creation. Never use these settings with real data.

## Frontend setup

The Angular 22 frontend requires Node.js `^22.22.3`, `^24.15.0`, or `>=26.0.0`
and npm. It was tested with Node 26 and npm 11. Start the backend first, then
in a separate terminal run:

```bash
cd frontend
npm ci
npm start
```

Open `http://localhost:4200`. The development server proxies `/api/**` to the
backend at `http://localhost:8080`; use `localhost` as the frontend host for
the backend's configured allowed origin. Register a patient, or sign in with
the demo administrator to invite a doctor by name, specialization and email.
Working SMTP is required to deliver the single-use invitation, which expires
after 24 hours. The doctor follows the link and chooses a password before
signing in or appearing in the directory. Administrators can resend an expired
or revoked invitation, or revoke a pending one; resending invalidates earlier
links. If the activation page is refreshed, open the email link again.
Existing doctor accounts remain active. Email ownership does not verify medical
licensure. Use synthetic data only.

The invitation list shows delivery as queued, sent, failed or unknown, along
with attempt and retry information. Refresh the list to see updates; sent
means SMTP accepted the message, not that it reached the inbox. Invitations
are queued transactionally and their tokens are stored encrypted with the
outbox key while delivery is pending. The worker retries SMTP failures up to
five attempts, with one-, two-, four- and eight-minute delays, and recovers
interrupted attempts after a two-minute lease. Multiple application instances
must use the same key and synchronized clocks.

SMTP cannot guarantee exactly-once delivery: an interrupted attempt may have
been accepted and a retry may send a duplicate containing the same link.
Resend creates a new link and invalidates earlier ones. Revocation and
activation clear pending payloads; completed or failed deliveries also clear
them, and expired payloads are cleared on the next worker poll. A previously
started SMTP send cannot be recalled. Old queued invitations without a stored
payload remain unknown; administrators can resend them. If a final attempt is
interrupted, its outcome is also unknown and the administrator can resend.

Doctors must set and save weekly availability before patients can book.
Schedules use the doctor's selected IANA time zone (UTC for existing doctors
until changed), can have multiple non-overlapping ranges per day, and repeat
every week. A range may end at 24:00 local time; overnight hours require
separate ranges on the two days. Nonexistent spring-forward slots are skipped;
repeated fall-back slots are offered twice with distinct UTC offsets. Doctors
can also block a full local date or selected hours without changing the weekly
schedule. A time-off interval during a fall-back overlap applies to both
occurrences. Changing the doctor's time zone reinterprets saved weekly hours
and time-off dates; existing appointments remain at their UTC instants.
Overlapping time-off blocks combine;
all blocks affecting a slot must be removed to reopen it. Adding time off or
removing hours does not cancel existing appointments. Before confirming time
off, doctors review upcoming scheduled, confirmed and in-progress visits in the
requested interval. Confirming sends each affected patient an in-app notice; it
does not cancel or reschedule the appointment. If conflicts change during
review, the doctor must review again. Weekly schedule edits do not send these
notices. Patients can reschedule their own scheduled (not confirmed) visits to
another available future slot with the same doctor. The appointment is moved
only when the new slot is secured, and the doctor receives an in-app notice.
For a confirmed visit, the patient can instead request an available future slot.
Only one request can be pending per appointment, and the patient can withdraw it
before submitting another. The proposed slot is **not reserved**. The assigned
doctor can accept or decline; acceptance checks availability again and moves
the confirmed appointment atomically. If the slot is no longer available or
has passed, acceptance fails and the request remains pending until it is
declined or withdrawn. The visit remains unchanged until acceptance, and
existing notes and prescriptions remain attached. Cancelling, completing, or
marking the visit no-show automatically closes a pending request. Both
participants receive in-app updates for the other participant's request actions.
Appointment reminders are sent during the five minutes leading up to the 24-hour
and 1-hour marks before the current appointment time. Each participant can
choose in-app notifications, email, both, or neither for each reminder. In-app
reminders are on by default; email is opt-in. Email uses the account email
address and requires SMTP configuration. Reminder delivery is recorded per
appointment start time and lead time, so rescheduled visits use their new time.
Cancelled or completed visits are not reminded.
Patients can join a waitlist for a currently occupied slot within the doctor's
availability. If an appointment is cancelled or moved, the system offers the
open slot to the earliest waiting patient for 15 minutes. The slot is held
against other bookings during that offer. The patient must accept to book; the
system never books automatically. If the offer expires or the patient withdraws,
the next waiting patient gets an offer. Patients can withdraw or rejoin their
own waitlist entries.

The appointment's patient and doctor can view recorded rescheduling history,
including the old and new times, actor, and change time. History begins when
this feature is enabled; earlier reschedules cannot be reconstructed. It does
not include status changes or failed requests and is not a compliance audit.
Booking and rescheduling use the browser's local date and time zone, with each
slot's UTC offset shown to distinguish repeated daylight-saving times. The
application sends and stores appointment instants in UTC. Doctor availability
and time-off schedules use the doctor's configured time zone.

The access token is stored in memory only: refreshing the page signs you out.
It expires after 15 minutes, and there is no refresh-token flow. Changing a
password increments the account's token version, immediately invalidating
previous access tokens; the user must sign in again. Password recovery uses a
single-use 30-minute link and requires working SMTP credentials. Set
`APP_FRONTEND_URL` to the public frontend origin so links open the right site.
Demo billing does not process or verify payments.

Run frontend checks from `frontend`:

```bash
npm test -- --watch=false
npm run build
```

GitHub Actions runs the backend suite against H2 and a disposable MySQL 8
service, plus the frontend tests and production build, on pushes and pull
requests. The MySQL suite tests both fresh migrations and a legacy schema
upgrade. The MySQL credentials in the workflow are for that isolated CI service
only. Requiring these checks before merging is a separate repository
branch-protection setting.

API endpoints (base URL `http://localhost:8080/api`):

- `POST /auth/register`: JSON `{"email":"patient@example.com","password":"a-long-password"}`.
  Returns the created account and sends a verification email. New patient
  accounts cannot sign in until verified. Passwords must be at least 12
  characters and at most 72 UTF-8 bytes.
- `POST /auth/email-verification-requests`: public; body
  `{"email":"patient@example.com"}`. Always returns the same 202 response
  whether or not an unverified account exists. Verification messages are
  throttled to one per minute per account.
- `POST /auth/email-verifications`: public; body
  `{"token":"the-single-use-email-token"}`. Returns 204 on success and
  consumes the token. Links expire after 24 hours. Existing doctor accounts
  must reverify after migration; patient and administrator statuses are unchanged.
- `POST /auth/doctor-invitations/accept`: public; body
  `{"token":"the-single-use-invitation-token","password":"a-long-password"}`.
  Returns 204 on success, verifies the email and activates the doctor account.
  Invalid, expired, revoked or previously used links cannot activate an account.
- `POST /auth/login`: same JSON; returns `accessToken`, `tokenType`, and
  `expiresIn` in seconds. Login requests are limited to 30 per minute per
  client IP, with an additional limit of five failed attempts per email per
  15-minute window. A successful login clears that email's failed-attempt
  counter. It also sets a rotating, HttpOnly refresh-token cookie.
- `POST /auth/refresh`: public; rotates the refresh cookie and returns a new
  15-minute access token. Refresh tokens are random, stored only as hashes,
  expire after 30 days, and are single-use. Reuse of a rotated token revokes
  that session family.
- `POST /auth/logout`: revokes the refresh-token session family and clears the
  refresh cookie. A revoked session's access tokens are rejected immediately.
  Refresh and logout requests require the configured frontend `Origin` to
  prevent cross-site cookie requests.
- `POST /auth/change-password`: authenticated; body
  `{"currentPassword":"the-current-password","newPassword":"a-new-long-password"}`.
  Returns 204 and invalidates all existing access and refresh tokens for the
  account.
- `POST /auth/password-reset-requests`: public; body
  `{"email":"patient@example.com"}`. Always returns the same 202 response
  whether or not the account exists. Reset emails to an account are throttled
  to one per minute.
- `POST /auth/password-resets`: public; body
  `{"token":"the-single-use-email-token","newPassword":"a-new-long-password"}`.
  Returns 204 on success, consumes the token, and invalidates all existing
  access and refresh tokens. Reset links expire after 30 minutes.
- Public registration is limited to 10 requests per hour per client IP.
  Password-reset and email-verification requests are each limited to 10 per
  hour per client IP; refresh and token redemption for reset, verification and
  doctor invitations are
  limited to 20 per minute per client IP. Limited requests return HTTP 429
  with a generic error and a `Retry-After` header. Client addresses use the
  direct connection address; forwarded headers are not trusted by default.
  Refresh cookies are `Secure` by default. For local HTTP development only,
  set `AUTH_REFRESH_COOKIE_SECURE=false`.
- `GET /auth/me`: send `Authorization: Bearer <accessToken>`; includes the
  account's `emailVerified` status.
- `GET /patients/me`, `PUT /patients/me`: the authenticated patient's own
  profile. The `PUT` body is `{"name":"Demo Patient","phone":"555-0101"}`;
  `GET` returns 404 until a profile is saved. Successful reads and updates are
  audited without recording profile details.
- `GET /patients/me/medical-history`: patient only; returns the patient's
  allergies and ongoing conditions, or null fields if no history is saved.
  Successful patient reads are audited.
- `PUT /patients/me/medical-history`: patient only; replaces both fields, each
  up to 2000 characters, for example
  `{"allergies":"Penicillin","conditions":"Asthma"}`. Use empty strings or
  `null` to clear a field. Reads and changes are audited without recording the
  medical values.
- `GET /patients/me/medical-history/access-grants`: patient only; lists each
  doctor permission as active, expired or revoked.
- `GET /patients/me/medical-history/access-activity`: patient only; paginated
  successful clinician reads of the patient's medical history and shared timeline.
  Optional filters are `doctorId` and `type` (`MEDICAL_HISTORY` or `TIMELINE`);
  `page` is zero-based, with 20 entries per page. Patient reads and unsuccessful
  requests are excluded, and doctor names reflect the current profile. This is not
  a complete log of every record access; FHIR share openings are listed separately.
- `POST /patients/me/medical-history/access-grants`: patient only; grant a
  doctor profile access using `{"doctorId":1,"durationDays":30}`. Durations
  from 1 through 90 days are accepted; the profile offers 7, 30 and 90 days.
  Duplicate active grants are rejected. Grant and revoke actions are audited.
- `DELETE /patients/me/medical-history/access-grants/{grantId}`: patient only;
  revokes an owned grant immediately. Repeating a revoke is safe.
- `POST /patients/me/fhir-shares`: patient only; create a read-only share with
  `{"categories":["LAB_RESULT"],"fromDate":"2027-01-01","throughDate":"2027-01-31","durationDays":7,"recipientEmail":"doctor@example.com"}`.
  Categories must be explicitly selected; dates are optional and expiry is
  limited to 1–30 days. The recipient must sign in to an email-verified doctor
  account matching `recipientEmail`; this does not verify licensure. The
  response includes a one-time token; only its hash is stored.
- `GET /patients/me/fhir-shares`: patient only; lists scope, expiry, revocation
  state, and successful access timestamps, never the secret token.
- `DELETE /patients/me/fhir-shares/{shareId}`: patient only; immediately
  revokes an owned share.
- `POST /external/fhir-shares/access`: requires an authenticated doctor whose
  verified account email exactly matches the share recipient, plus the share
  secret in the `X-FHIR-Share-Token` header. Returns only the selected FHIR R4
  resources; mismatched doctor accounts receive 403, while invalid, expired,
  and revoked tokens return 404. Responses are marked `no-store`; successful
  access is timestamped and creates a PHI-free in-app notification for the
  patient. The web client removes the token from the URL before accessing the
  share, and forwards it through sign-in using navigation state.
- `POST /doctors`: admin only, creates an inactive doctor and sends an invitation;
  body `{"email":"doctor@example.com","name":"Demo Doctor","specialization":"General"}`.
- `GET /doctors/invitations`: admin only, lists pending, expired and revoked
  invitations for inactive doctor accounts, including `deliveryStatus`
  (`QUEUED`, `SENT`, `FAILED`, or `UNKNOWN`). `SENT` indicates SMTP
  acceptance, not delivery to the inbox. `deliveryAttempts`, `lastAttemptAt`,
  `nextAttemptAt` and `deliveryError` describe the latest delivery state;
  errors are `SMTP_ERROR`, `KEY_ERROR`, `EXPIRED` or `INTERRUPTED`.
- `POST /doctors/invitations/{doctorId}/resend`: admin only, sends a new
  24-hour invitation and invalidates the previous link.
- `DELETE /doctors/invitations/{doctorId}`: admin only, revokes the invitation
  without activating the account.
- `GET /doctors`: authenticated directory of active doctors. Each doctor includes a
  `timezone` IANA time-zone ID.
- `GET /doctors/me/patient-history-grants`: doctor only; lists patient IDs and
  expirations for active shares, without exposing medical details.
- `GET /doctors/me/patients/{patientId}/medical-history`: doctor only; returns
  history only while the patient has an active grant. Successful reads are
  audited without recording clinical values.
- `GET /doctors/{id}/reviews`: authenticated users can list the doctor's latest
  visible verified reviews and any public doctor responses. Patient identities
  are not included.
- `GET /doctor/reviews`: doctor only; lists the signed-in doctor's latest 100
  reviews, including hidden status.
- `PUT /doctor/reviews/{id}/response`: assigned doctor only; adds or edits a
  public response using `{"response":"Thank you for sharing your feedback."}`.
  Responses are limited to 1000 characters; hidden reviews cannot be answered.
- `DELETE /doctor/reviews/{id}/response`: assigned doctor only; removes an
  existing response. Additions, edits and removals are recorded in the audit
  events.
- `GET /doctors/me/availability`: the signed-in doctor's recurring schedule
  and time zone, for example `{"timezone":"America/New_York","windows":[]}`.
- `PUT /doctors/me/availability`: doctor only; replaces the entire weekly
  schedule and sets its time zone. Example:
  `{"timezone":"America/New_York","windows":[{"day":"MONDAY","startMinute":540,"endMinute":1020}]}`.
  Minutes are measured from midnight in that zone, use 30-minute boundaries,
  and end minutes may be 1440. Ranges on the same day must not overlap. An
  empty `windows` array closes the schedule. Omitting `timezone` preserves
  the current setting. Previously booked visits are retained at their UTC
  instants.
- `GET /doctors/me/time-off`: list the signed-in doctor's date-specific blocks.
- `POST /doctors/me/time-off/preview`: doctor only; review upcoming scheduled
  and confirmed appointments for a block in the doctor's time zone, for example
  `{"date":"2030-01-07","startMinute":540,"endMinute":600}`. Returns
  appointment IDs, patient IDs, start times and statuses. Boundaries are in
  30-minute increments, and `0` to `1440` covers the whole day.
- `POST /doctors/me/time-off`: doctor only; confirm the block with the exact
  IDs, start times and statuses returned by preview, for example
  `{"block":{"date":"2030-01-07","startMinute":540,"endMinute":600},"acknowledged":[{"id":1,"startsAt":"2030-01-07T09:00:00Z","status":"CONFIRMED"}]}`.
  Use an empty `acknowledged` array when there are no conflicts. A `409` means
  the affected appointment set, times or statuses changed; preview again before
  retrying. Confirmation adds the block and sends in-app appointment notices
  atomically. Blocks may overlap and do not cancel existing appointments.
- `DELETE /doctors/me/time-off/{id}`: doctor only; remove an owned block.
  Slots reopen only if weekly availability permits them, no other block
  overlaps, and no active appointment already occupies them.
- `GET /doctors/{id}/slots?date=2030-01-07`: authenticated users can list
  future, unbooked slots on the date in that doctor's time zone. The result is
  a JSON array of UTC timestamps. The list is advisory: another booking or schedule change may
  make a slot unavailable before it is submitted.
- `GET /doctors/{id}/waitlist-slots?date=2030-01-07`: patients can list future
  occupied slots that fall within a doctor's availability and are not blocked
  by time off. The date uses the doctor's time zone.
- `GET /waitlist`: patient only; list the patient's own waitlist entries.
- `POST /waitlist`: patient only; join an occupied slot using
  `{"doctorId":1,"startsAt":"2030-01-07T14:00:00Z"}`. Joining does not reserve
  the slot or create an appointment. Duplicate active entries return `409`.
- `POST /waitlist/{id}/accept`: patient only; accept an active 15-minute offer.
  Creates the appointment atomically and returns its `appointmentId` and the
  updated waitlist entry. Expired offers return `409`.
- `DELETE /waitlist/{id}`: patient only; withdraw an owned waiting entry or
  active offer. Withdrawing an active offer immediately advances to the next
  waiting patient.
- `POST /appointments`: patient only, body
  `{"doctorId":1,"startsAt":"2030-01-01T14:00:00Z"}`. Use a future UTC instant
  returned from the doctor's saved availability and outside time-off blocks. A
  doctor can have only one non-cancelled appointment
  per slot. Existing doctors start
  with no availability and must set their schedules before new bookings.
- `GET /appointments/{id}/medical-history`: assigned doctor only, for an
  upcoming scheduled or confirmed appointment, and only while the patient has
  granted that doctor active access. Returns only the patient's allergies and
  ongoing conditions; past or terminal appointments are not eligible.
  Successful access is audited without recording those values. Use synthetic
  data only.
- `GET /appointments/{id}/pre-visit-intake`: the appointment's patient and
  assigned doctor only; returns `204` until the patient submits an intake.
- `PUT /appointments/{id}/pre-visit-intake`: owning patient only, before a
  scheduled or confirmed appointment starts; accepts a required `visitReason`
  (up to 1,000 characters), optional `recentUpdates` (up to 3,000 characters),
  and optional `accessibilityNeeds` (up to 1,000 characters). The assigned
  doctor receives an in-app notification. Reads and changes are audited without
  recording intake text in audit events. Intake is patient-authored and is not
  automatically triaged or used to provide diagnoses.
- `GET /appointments/{id}/visit-summary`: the appointment's patient and assigned
  doctor only, after completion. Returns `204` until a summary is published.
- `PUT /appointments/{id}/visit-summary`: assigned doctor only, after completion;
  body
  `{"summary":"Synthetic visit summary","followUpInstructions":"Synthetic instructions","followUpDate":"2030-01-02"}`.
  The follow-up date is optional and cannot be in the past. A selected date
  triggers one in-app patient reminder on that UTC calendar date. Summary edits
  are recorded in appointment activity without copying summary text into audit
  events.
- `GET /appointments`: patients see their own, doctors see theirs, and admins
  see all. Responses include `checkedInAt` when the patient has checked in.
- `GET /care-overview`: patient only; returns up to five upcoming visits, five
  recent published lab results, five recent visit summaries, and ten open or
  help-requested follow-up tasks. The response is scoped to the signed-in patient.
- `GET /doctor/follow-up-task-queue`: doctor only; returns up to 50 tasks for
  the assigned doctor's patients that are marked `NEEDS_HELP` or still `OPEN`
  after their UTC due date. Results are scoped to the signed-in doctor.
- `GET /patient/medications`: patient only; returns up to 100 prescriptions
  from the signed-in patient's visits with refill request history.
- `POST /patient/prescriptions/{prescriptionId}/refill-requests`: owning patient
  only, for a prescription from a completed visit; accepts an optional note up
  to 500 characters. A pending request for the same prescription prevents another.
- `GET /doctor/refill-requests`: doctor only; returns up to 100 pending requests
  for that doctor's patients.
- `PATCH /doctor/refill-requests/{requestId}`: assigned doctor only; accepts
  `{"status":"APPROVED","note":"Optional synthetic review note"}` or
  `{"status":"DECLINED","note":"Optional synthetic review note"}`. Decisions are
  audited and notify the patient.
- `POST /appointments/{id}/check-in`: owning patient only; check in to a scheduled
  or confirmed visit from 30 minutes before through 30 minutes after its start.
  Repeated check-in requests are idempotent. The assigned doctor receives an
  in-app notice, and the check-in is recorded in the appointment activity.
- `GET /appointments/waiting-room`: assigned doctor only; returns checked-in
  scheduled and confirmed visits, ordered by arrival time and then scheduled
  start time.
- `GET /appointments/{id}/review`: patient only; returns that patient's review
  and any doctor response, or no content if no review exists.
- `POST /appointments/{id}/review`: patient only; submits one 1-to-5-star
  verified review after the appointment is completed. An optional comment may
  contain up to 1000 characters.
- `PATCH /appointments/{id}/reschedule`: patient only, for an owned `SCHEDULED`
  appointment; body `{"startsAt":"2030-01-01T10:00:00Z"}`. The new slot must
  satisfy the same availability and future-time requirements as booking. A
  successful move retains the appointment ID, patient, doctor and status,
  releases the old slot, records the change, and notifies the doctor in-app.
  These actions are atomic. A rejected request leaves the original appointment
  unchanged and creates no history entry.
- `GET /appointments/{id}/reschedule-history`: the appointment's patient and
  assigned doctor only. Returns recorded changes newest first with `actorId`,
  `actorRole`, `previousStartsAt`, `newStartsAt` and `changedAt`. Only
  successful reschedules made after this feature was enabled are recorded,
  including doctor-approved requests. The actor is the user who made the move.
- `GET /appointments/{id}/reschedule-requests`: the appointment's patient and
  assigned doctor only. Returns requests newest first, including their proposed
  time, status, and request and resolution timestamps.
- `POST /appointments/{id}/reschedule-requests`: patient only, for an owned
  `CONFIRMED` appointment; body `{"startsAt":"2030-01-01T10:00:00Z"}`.
  The slot must be currently available and future, but is not reserved.
  Only one request may be pending. Returns `201` and notifies the doctor.
- `POST /appointments/{id}/reschedule-requests/{requestId}/accept`: assigned
  doctor only. Rechecks the slot under the booking lock; on success atomically
  moves the still-confirmed visit, records rescheduling history, accepts the
  request and notifies the patient. An unavailable or expired slot returns
  `409` and leaves the request pending and appointment unchanged.
- `POST /appointments/{id}/reschedule-requests/{requestId}/decline`: assigned
  doctor only; declines a pending request and notifies the patient.
- `POST /appointments/{id}/reschedule-requests/{requestId}/withdraw`: owning
  patient only; withdraws a pending request and notifies the doctor. Both
  decline and withdrawal leave the appointment unchanged. Pending requests are
  automatically marked `CLOSED` when the appointment is cancelled or completed.
  - `GET /appointments/{id}/activity`: the appointment's patient and assigned
    doctor only. Returns recorded booking, check-in, visit-state, status,
    rescheduling, reschedule-request, visit-summary, lab-result and follow-up-task
    events in chronological order, with the actor, role and timestamp. Successful reschedules include the
    previous and new times. This is a workflow summary, not a complete audit log;
    earlier events not captured by existing event records cannot be reconstructed.
  - `PATCH /appointments/{id}/status`: body `{"status":"CONFIRMED"}`. A doctor
    can confirm a scheduled appointment, start a checked-in visit with
    `IN_PROGRESS`, or complete a confirmed or in-progress appointment;
    either participant can cancel a scheduled or confirmed appointment. Only the
    assigned doctor can mark a scheduled or confirmed appointment `NO_SHOW`,
    only once its scheduled start time has passed and the patient has not checked
    in. A no-show is a terminal workflow outcome and closes any pending
    reschedule request.
- `POST /appointments/{id}/prescriptions`: the assigned doctor can add a
  synthetic prescription after confirmation or while the visit is in progress; body
  `{"medication":"Demo medication","dosage":"Demo dosage","instructions":"Synthetic example"}`.
- `GET /appointments/{id}/prescriptions`: available to the appointment's
  patient and assigned doctor only.
- Medication refill requests are demo workflow records only. Approval does not
  create, renew, or authorize a prescription and is not medical advice.
- `POST /appointments/{id}/lab-orders`: assigned doctor only, after confirmation
  or while a visit is in progress or completed; body
  `{"testName":"Synthetic panel","instructions":"Synthetic instructions"}`.
- `GET /appointments/{id}/lab-orders`: available to the appointment's patient
  and assigned doctor only. Unpublished results are returned as `null`.
- `PUT /appointments/{id}/lab-orders/{orderId}/result`: assigned doctor only;
  publishes or corrects the result text, and notifies the patient. Changes are
  audited without copying result content into audit events.
- `GET /appointments/{id}/follow-up-tasks`: available to the appointment's
  patient and assigned doctor only.
- `POST /appointments/{id}/follow-up-tasks`: assigned doctor only after the
  appointment is completed; body
  `{"title":"Review the care plan","description":"Synthetic task details","dueDate":"2030-01-02"}`.
- `PATCH /appointments/{id}/follow-up-tasks/{taskId}/status`: the patient can
  set `COMPLETED` or `NEEDS_HELP`; the assigned doctor can reopen a task by
  setting `OPEN`. Patients receive a one-time in-app reminder when an open task
  is due. Changes are audited without copying task text into audit events.
- `POST /appointments/{id}/notes`: assigned doctor only after confirmation or
  while the visit is in progress; body `{"content":"Synthetic example"}`.
- `GET /appointments/{id}/notes`: available to the appointment's patient and
  assigned doctor only.
- `POST /invoices`: admin only, for a completed appointment, with body
  `{"appointmentId":1,"amount":125.50,"currency":"USD"}`. Only one invoice
  is permitted per appointment.
- `GET /invoices`: patients see their invoices; admins see all.
- `PATCH /invoices/{id}/mark-paid`: admin only. This records a **manual demo
  status** and does not charge a card or verify payment.
- `GET /notifications`: returns the latest 100 in-app notifications for the
  current user. `PATCH /notifications/{id}/read` marks an owned notification
  as read. Appointment-related notifications use the appointment ID as
  `resourceId`; invoice notifications use the invoice ID. Booking and patient
  rescheduling create in-app notices for both participants; status changes
  notify the other participant. Booking, status, rescheduling and reminder
  notices link back to the appointment. Summary and lab-result publication,
  follow-up task changes and due reminders notify the relevant participant
  in-app. Booking confirmations and appointment
  changes are emailed to the relevant participants. Appointment reminder
  emails are opt-in; there is no SMS delivery.
- `GET /notification-preferences`: returns the signed-in user's reminder
  delivery settings. `PUT /notification-preferences` replaces all settings;
  for example
  `{"inApp24Hours":true,"email24Hours":false,"inApp1Hour":true,"email1Hour":true}`.
  In-app reminders are enabled by default and email reminders are disabled by
  default. Preferences apply independently to the 24-hour and 1-hour reminders.
  A time-off conflict notice identifies the affected appointment and indicates
  that it was not automatically cancelled. Rescheduling and request notices
  link to the appointment's details.
- `GET /audit-events`: admin only; returns a paginated event feed (25 per page,
  maximum 100) and accepts optional `actorId`, `action`, `resourceType`,
  `resourceId`, `from`, and `through` filters. Action and resource-type filters
  are case-insensitive substring matches; date filters accept ISO-8601 instants.
  The demo records successful registration and login, patient profile and
  medical-history reads, updates and sharing grants/revocations, appointment
  and invoice reads and changes, follow-up task creation and status changes,
  doctor review response changes, note and prescription creation and reads,
  availability and time-off changes, email verification and password updates.
  Events contain identifiers, actions and timestamps, not clinical content or
  credentials. Failed attempts and some other reads are not recorded; logs are
  neither tamper-proof nor a compliance solution.

Run backend tests with `mvn test` from the backend directory. They use an
in-memory H2 database by default and do not run the MySQL migrations.

To run the same suite against MySQL, first create a **disposable, empty local
database** and a dedicated `healthcare_test` user with privileges limited to
that database. The suite **drops and recreates application tables**; never
point it at a database containing data you need. Application tables and the
Flyway history table must not exist when the suite starts; they are removed
after each test class.

```bash
export HEALTHCARE_MYSQL_TEST_URL='jdbc:mysql://127.0.0.1:3306/healthcare_test_demo?sslMode=REQUIRED'
export HEALTHCARE_MYSQL_TEST_USERNAME='healthcare_test'
export HEALTHCARE_MYSQL_TEST_PASSWORD='<test-user-password>'
mvn test
```

The test URL must use `127.0.0.1`, an explicit port, and a database name
matching `healthcare_test_` followed by lowercase letters or digits. Adjust
the TLS settings only for your local test server. Unset the three
`HEALTHCARE_MYSQL_TEST_*` variables to return to H2.

## Planned work

Full medical records, real payments, email/SMS delivery, comprehensive audit
controls, deployment and operational controls remain
unimplemented. Documents in `docs/` contain earlier proposals, not a description
of current functionality.
