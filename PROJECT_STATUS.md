# Project status

Early development. The backend supports patient registration and profiles,
doctor account provisioning, weekly UTC availability, date-specific time off and
conflict review with patient in-app notices,
appointments with patient rescheduling, confirmed-visit rescheduling requests and
recorded rescheduling history, synthetic notes and prescriptions,
manual demo invoices, in-app notifications and selected audit events. An Angular
frontend provides role-specific demo workflows. See
[README.md](README.md) for setup and API details.

Flyway versions the MySQL schema, with explicit opt-in for existing demo
databases. GitHub Actions runs backend tests on H2 and disposable MySQL,
including fresh and legacy migrations, and frontend tests and a production build
on pushes and pull requests.

Full medical records, real payment processing, email/SMS delivery, comprehensive
audit controls, CD and deployment are not implemented.
The system has not been assessed for healthcare compliance and must not be used
with real patient data.
