# Project status

Early development. The backend supports patient registration and profiles,
doctor account provisioning, doctor-time-zone weekly availability and time off,
conflict review with patient in-app notices,
appointments with patient pre-visit intake and rescheduling, confirmed-visit
rescheduling requests,
no-show tracking, recorded rescheduling history and an appointment activity
timeline, specialist referral booking linked to scheduled appointments and
rescheduling/cancellation, completion summaries, synthetic
notes, prescriptions and refill requests, lab orders/results
with patient acknowledgments, clarification requests and assigned-doctor
response queue, specialist referrals with patient status tracking and receiving
doctor queues, clinician-entered preventive-care tracking, patient-reported
allergy reconciliation with clinician-confirmed updates, medication dose history
with clinician follow-up and medication reconciliation,
follow-up tasks, patient care overviews, manual demo invoices,
configurable appointment reminders, patient waitlists with
sequential timed offers, in-app notifications and selected audit events. An
Angular frontend provides role-specific demo workflows. See
[README.md](README.md) for setup and API details.

Flyway versions the MySQL schema, with explicit opt-in for existing demo
databases. GitHub Actions runs backend tests on H2 and disposable MySQL,
including fresh and legacy migrations, and frontend tests and a production build
on pushes and pull requests.

Full medical records, real payment processing, general email/SMS delivery beyond
opted-in appointment reminder emails, comprehensive audit controls, CD and
deployment are not implemented.
The system has not been assessed for healthcare compliance and must not be used
with real patient data.
