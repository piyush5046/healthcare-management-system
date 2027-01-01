# 📊 Database Schema - Healthcare Management System

> **Historical proposal, not the current schema.** The SQL and retention or
> compliance claims below have not been validated; do not execute or rely on
> them. See the [README](../README.md) for current functionality.

Complete database design, entity relationships, and SQL schema.

---

## 📈 Database Overview

- **Database Name**: `healthcare_management`
- **Engine**: MySQL 8.0+
- **Collation**: utf8mb4_unicode_ci
- **Connection Pool**: HikariCP
- **Entities**: 8 main tables + related tables
- **Relations**: One-to-many, many-to-one relationships

---

## 🗂️ Entity Relationship Diagram (ERD)

```
┌──────────────┐
│   USERS      │
├──────────────┤
│ id (PK)      │◄─────┐
│ email        │      │
│ password     │      │
│ firstName    │      │
│ lastName     │      │
│ role         │      │
│ phone        │      │
│ dateOfBirth  │      │
│ createdAt    │      │
│ updatedAt    │      │
└──────────────┘      │
      │               │
      ├───────────────┤
      │               │
      ▼               ▼
┌──────────────┐ ┌──────────────┐
│  PATIENTS    │ │   DOCTORS    │
├──────────────┤ ├──────────────┤
│ id (PK)      │ │ id (PK)      │
│ userId (FK)  │ │ userId (FK)  │
│ bloodType    │ │ licenseNo    │
│ allergies    │ │ specialize   │
│ medicalHist  │ │ experience   │
│ emergency    │ │ availHours   │
│ createdAt    │ │ createdAt    │
│ updatedAt    │ │ updatedAt    │
└──────┬───────┘ └──────┬───────┘
       │                │
       └────────┬───────┘
                ▼
      ┌──────────────────────┐
      │  APPOINTMENTS        │
      ├──────────────────────┤
      │ id (PK)              │
      │ patientId (FK)       │
      │ doctorId (FK)        │
      │ appointmentDate      │
      │ status               │
      │ notes                │
      │ attachments          │
      │ createdAt            │
      │ updatedAt            │
      └──────┬───────────────┘
             │
      ┌──────┴─────────────────────┐
      │                            │
      ▼                            ▼
┌──────────────┐        ┌──────────────┐
│PRESCRIPTIONS │        │  PAYMENTS    │
├──────────────┤        ├──────────────┤
│ id (PK)      │        │ id (PK)      │
│ appntId (FK) │        │ patientId(FK)│
│ doctorId(FK) │        │ appntId(FK)  │
│ patientId(FK)│        │ amount       │
│ medication   │        │ status       │
│ dosage       │        │ method       │
│ duration     │        │ transId      │
│ refills      │        │ createdAt    │
│ createdAt    │        │ updatedAt    │
│ updatedAt    │        └──────────────┘
└──────────────┘

┌──────────────┐        ┌──────────────┐
│MEDICAL_REC   │        │ AUDIT_LOGS   │
├──────────────┤        ├──────────────┤
│ id (PK)      │        │ id (PK)      │
│ patientId(FK)│        │ userId (FK)  │
│ recordDate   │        │ action       │
│ recordType   │        │ entity       │
│ description  │        │ entityId     │
│ attachment   │        │ changes (JSON)
│ createdAt    │        │ timestamp    │
│ updatedAt    │        └──────────────┘
└──────────────┘
```

---

## 📋 Detailed Schema

### 1. USERS Table
```sql
CREATE TABLE users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  email VARCHAR(255) UNIQUE NOT NULL,
  password VARCHAR(255) NOT NULL,
  first_name VARCHAR(100) NOT NULL,
  last_name VARCHAR(100) NOT NULL,
  role VARCHAR(50) NOT NULL DEFAULT 'PATIENT',
  phone VARCHAR(20),
  date_of_birth DATE,
  is_active BOOLEAN DEFAULT TRUE,
  email_verified BOOLEAN DEFAULT FALSE,
  phone_verified BOOLEAN DEFAULT FALSE,
  last_login TIMESTAMP,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  created_by VARCHAR(100),
  updated_by VARCHAR(100),
  
  INDEX idx_email (email),
  INDEX idx_role (role),
  INDEX idx_created_at (created_at)
);
```

**Columns**:
- `id`: Unique user identifier
- `email`: Unique email address
- `password`: BCrypt hashed password
- `role`: PATIENT, DOCTOR, ADMIN, NURSE
- `is_active`: Account status
- `email_verified`: Email verification status
- `created_at`: Account creation timestamp
- `updated_at`: Last modification timestamp

---

### 2. PATIENTS Table
```sql
CREATE TABLE patients (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL UNIQUE,
  blood_type VARCHAR(10),
  allergies TEXT,
  emergency_contact VARCHAR(20),
  emergency_contact_name VARCHAR(100),
  medical_history_id BIGINT,
  date_of_birth DATE,
  gender VARCHAR(10),
  address TEXT,
  city VARCHAR(100),
  state VARCHAR(100),
  postal_code VARCHAR(20),
  country VARCHAR(100),
  insurance_provider VARCHAR(100),
  insurance_number VARCHAR(50),
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_user_id (user_id),
  INDEX idx_blood_type (blood_type),
  INDEX idx_created_at (created_at)
);
```

**Columns**:
- `user_id`: Reference to users table
- `blood_type`: Blood type (A, B, AB, O)
- `allergies`: List of allergies (TEXT for multiple)
- `emergency_contact`: Emergency contact phone
- `insurance_provider`: Health insurance provider
- `insurance_number`: Insurance policy number

---

### 3. DOCTORS Table
```sql
CREATE TABLE doctors (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL UNIQUE,
  license_number VARCHAR(100) UNIQUE NOT NULL,
  specialization VARCHAR(100) NOT NULL,
  qualification VARCHAR(255),
  experience_years INT,
  consultation_fee DECIMAL(10, 2),
  bio TEXT,
  clinic_address TEXT,
  clinic_phone VARCHAR(20),
  available_from TIME,
  available_to TIME,
  available_days VARCHAR(100),
  per_patient_time INT DEFAULT 30,
  max_patients_per_day INT DEFAULT 20,
  is_available BOOLEAN DEFAULT TRUE,
  rating DECIMAL(3, 2),
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_user_id (user_id),
  INDEX idx_specialization (specialization),
  INDEX idx_license_number (license_number),
  INDEX idx_is_available (is_available)
);
```

**Columns**:
- `license_number`: Medical license number
- `specialization`: Medical specialization (Cardiology, etc.)
- `consultation_fee`: Fee per appointment
- `available_days`: JSON array or CSV of available days
- `per_patient_time`: Appointment duration in minutes
- `max_patients_per_day`: Maximum appointments per day

---

### 4. APPOINTMENTS Table
```sql
CREATE TABLE appointments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  patient_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  appointment_date DATETIME NOT NULL,
  status VARCHAR(50) DEFAULT 'SCHEDULED',
  appointment_type VARCHAR(50),
  consultation_mode VARCHAR(50),
  notes TEXT,
  medical_history_summary TEXT,
  symptoms TEXT,
  attachments JSON,
  payment_status VARCHAR(50) DEFAULT 'PENDING',
  amount DECIMAL(10, 2),
  cancellation_reason TEXT,
  cancelled_by VARCHAR(100),
  cancelled_at TIMESTAMP NULL,
  completed_at TIMESTAMP NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE CASCADE,
  FOREIGN KEY (doctor_id) REFERENCES doctors(id) ON DELETE CASCADE,
  INDEX idx_patient_id (patient_id),
  INDEX idx_doctor_id (doctor_id),
  INDEX idx_appointment_date (appointment_date),
  INDEX idx_status (status),
  INDEX idx_created_at (created_at)
);
```

**Columns**:
- `status`: SCHEDULED, CONFIRMED, IN_PROGRESS, COMPLETED, CANCELLED
- `appointment_type`: REGULAR, FOLLOW_UP, EMERGENCY
- `consultation_mode`: ONLINE, IN_PERSON, PHONE
- `payment_status`: PENDING, COMPLETED, FAILED
- `attachments`: JSON array of file references

---

### 5. PRESCRIPTIONS Table
```sql
CREATE TABLE prescriptions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  appointment_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  patient_id BIGINT NOT NULL,
  medication_name VARCHAR(255) NOT NULL,
  dosage VARCHAR(100),
  duration VARCHAR(100),
  frequency VARCHAR(100),
  route_of_administration VARCHAR(100),
  instructions TEXT,
  refill_count INT DEFAULT 0,
  refills_remaining INT DEFAULT 0,
  precautions TEXT,
  side_effects TEXT,
  prescribed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  expiry_date DATE,
  status VARCHAR(50) DEFAULT 'ACTIVE',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE,
  FOREIGN KEY (doctor_id) REFERENCES doctors(id) ON DELETE CASCADE,
  FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE CASCADE,
  INDEX idx_patient_id (patient_id),
  INDEX idx_doctor_id (doctor_id),
  INDEX idx_appointment_id (appointment_id),
  INDEX idx_status (status),
  INDEX idx_expiry_date (expiry_date)
);
```

**Columns**:
- `medication_name`: Name of medication
- `dosage`: Dosage quantity
- `frequency`: How often to take (e.g., 3 times daily)
- `refills_remaining`: Number of refills left
- `status`: ACTIVE, EXPIRED, DISCONTINUED

---

### 6. MEDICAL_RECORDS Table
```sql
CREATE TABLE medical_records (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  patient_id BIGINT NOT NULL,
  record_type VARCHAR(50) NOT NULL,
  record_date DATE NOT NULL,
  description TEXT,
  attachment_url VARCHAR(500),
  attachment_type VARCHAR(50),
  file_name VARCHAR(255),
  file_size BIGINT,
  diagnosis TEXT,
  treatment TEXT,
  doctor_id BIGINT,
  hospital_name VARCHAR(255),
  notes TEXT,
  is_critical BOOLEAN DEFAULT FALSE,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE CASCADE,
  FOREIGN KEY (doctor_id) REFERENCES doctors(id),
  INDEX idx_patient_id (patient_id),
  INDEX idx_record_type (record_type),
  INDEX idx_record_date (record_date),
  INDEX idx_is_critical (is_critical)
);
```

**Columns**:
- `record_type`: LAB_REPORT, IMAGING, TEST_RESULT, DIAGNOSIS, TREATMENT
- `attachment_url`: URL to stored document
- `is_critical`: Flag for critical medical information

---

### 7. PAYMENTS Table
```sql
CREATE TABLE payments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  patient_id BIGINT NOT NULL,
  appointment_id BIGINT,
  amount DECIMAL(10, 2) NOT NULL,
  status VARCHAR(50) DEFAULT 'PENDING',
  payment_method VARCHAR(50),
  transaction_id VARCHAR(255),
  reference_id VARCHAR(255),
  payment_gateway VARCHAR(50),
  payment_gateway_response JSON,
  invoice_number VARCHAR(100),
  invoice_url VARCHAR(500),
  receipt_url VARCHAR(500),
  discount_percentage DECIMAL(5, 2) DEFAULT 0,
  discount_amount DECIMAL(10, 2),
  tax_percentage DECIMAL(5, 2),
  tax_amount DECIMAL(10, 2),
  final_amount DECIMAL(10, 2),
  payment_date TIMESTAMP,
  failed_reason TEXT,
  retry_count INT DEFAULT 0,
  notes TEXT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE CASCADE,
  FOREIGN KEY (appointment_id) REFERENCES appointments(id),
  INDEX idx_patient_id (patient_id),
  INDEX idx_appointment_id (appointment_id),
  INDEX idx_status (status),
  INDEX idx_payment_date (payment_date),
  INDEX idx_transaction_id (transaction_id)
);
```

**Columns**:
- `status`: PENDING, COMPLETED, FAILED, CANCELLED, REFUNDED
- `payment_method`: CREDIT_CARD, DEBIT_CARD, UPI, NETBANKING, WALLET
- `payment_gateway`: RAZORPAY, STRIPE, PAYPAL
- `discount_percentage`: Promotional/insurance discount
- `tax_amount`: GST or other taxes

---

### 8. AUDIT_LOGS Table
```sql
CREATE TABLE audit_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT,
  action VARCHAR(50) NOT NULL,
  entity VARCHAR(100),
  entity_id BIGINT,
  old_values JSON,
  new_values JSON,
  description TEXT,
  ip_address VARCHAR(45),
  user_agent VARCHAR(500),
  status VARCHAR(50),
  error_message TEXT,
  timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  
  FOREIGN KEY (user_id) REFERENCES users(id),
  INDEX idx_user_id (user_id),
  INDEX idx_action (action),
  INDEX idx_entity (entity),
  INDEX idx_timestamp (timestamp)
);
```

**Columns**:
- `action`: CREATE, READ, UPDATE, DELETE, LOGIN, LOGOUT
- `entity`: PATIENT, DOCTOR, APPOINTMENT, PRESCRIPTION, etc.
- `old_values`: JSON of previous values
- `new_values`: JSON of new values
- `status`: SUCCESS, FAILURE

---

### Additional Tables

#### DOCTOR_AVAILABILITY Table
```sql
CREATE TABLE doctor_availability (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  doctor_id BIGINT NOT NULL,
  day_of_week INT (0-6),
  start_time TIME,
  end_time TIME,
  is_available BOOLEAN DEFAULT TRUE,
  max_appointments INT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (doctor_id) REFERENCES doctors(id) ON DELETE CASCADE,
  UNIQUE KEY unique_day (doctor_id, day_of_week),
  INDEX idx_doctor_id (doctor_id)
);
```

#### NOTIFICATIONS Table
```sql
CREATE TABLE notifications (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  notification_type VARCHAR(50),
  title VARCHAR(255),
  message TEXT,
  related_entity VARCHAR(100),
  related_entity_id BIGINT,
  is_read BOOLEAN DEFAULT FALSE,
  read_at TIMESTAMP NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_user_id (user_id),
  INDEX idx_is_read (is_read),
  INDEX idx_created_at (created_at)
);
```

#### RATINGS_REVIEWS Table
```sql
CREATE TABLE ratings_reviews (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  patient_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  appointment_id BIGINT,
  rating DECIMAL(3, 2),
  review_text TEXT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  
  FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE CASCADE,
  FOREIGN KEY (doctor_id) REFERENCES doctors(id) ON DELETE CASCADE,
  FOREIGN KEY (appointment_id) REFERENCES appointments(id),
  INDEX idx_doctor_id (doctor_id),
  INDEX idx_patient_id (patient_id)
);
```

---

## 🔑 Key Relationships

| Parent | Child | Cardinality | Type |
|--------|-------|-------------|------|
| USERS | PATIENTS | 1:1 | One-to-One |
| USERS | DOCTORS | 1:1 | One-to-One |
| USERS | AUDIT_LOGS | 1:many | One-to-Many |
| PATIENTS | APPOINTMENTS | 1:many | One-to-Many |
| DOCTORS | APPOINTMENTS | 1:many | One-to-Many |
| PATIENTS | PRESCRIPTIONS | 1:many | One-to-Many |
| PATIENTS | MEDICAL_RECORDS | 1:many | One-to-Many |
| PATIENTS | PAYMENTS | 1:many | One-to-Many |
| APPOINTMENTS | PRESCRIPTIONS | 1:many | One-to-Many |
| APPOINTMENTS | PAYMENTS | 1:many | One-to-Many |

---

## 📊 Indexes for Performance

| Table | Columns | Type | Purpose |
|-------|---------|------|---------|
| USERS | email | UNIQUE | Fast user lookup by email |
| USERS | role | INDEX | Filter by role |
| APPOINTMENTS | patient_id | INDEX | Find patient appointments |
| APPOINTMENTS | doctor_id | INDEX | Find doctor appointments |
| APPOINTMENTS | appointment_date | INDEX | Query by date range |
| PRESCRIPTIONS | patient_id | INDEX | Find prescriptions by patient |
| MEDICAL_RECORDS | patient_id | INDEX | Find records by patient |
| PAYMENTS | payment_date | INDEX | Find payments by date |

---

## 🔄 Database Constraints

### Primary Keys
- All tables have `id` as BIGINT PRIMARY KEY AUTO_INCREMENT
- Ensures unique identification and auto-increment

### Foreign Keys
- All foreign keys have ON DELETE CASCADE
- Ensures referential integrity
- Cascading deletes for data consistency

### Unique Constraints
- `users.email` - No duplicate emails
- `doctors.license_number` - No duplicate license numbers
- `users.user_id` in PATIENTS and DOCTORS - One profile per user

### NOT NULL Constraints
- Required fields marked as NOT NULL
- Ensures data quality and consistency

---

## 🎯 Migration Strategy

### Initial Setup
```sql
-- V1__Initial_Schema.sql
-- Creates all base tables
```

### Incremental Changes
```sql
-- V2__Add_Audit_Tables.sql
-- Adds audit logging capability

-- V3__Add_Notifications.sql
-- Adds notification system

-- V4__Add_Ratings.sql
-- Adds ratings and reviews
```

---

## 📈 Data Retention Policies

| Data | Retention | Archive |
|------|-----------|---------|
| AUDIT_LOGS | 3 years | Archive to warehouse |
| MEDICAL_RECORDS | Indefinite | HIPAA compliance |
| PAYMENTS | 7 years | Archive for tax compliance |
| NOTIFICATIONS | 1 year | Delete after archive |

---

## 🔐 HIPAA Compliance

- **Patient Privacy**: Medical data encrypted at rest
- **Access Logging**: All access logged in AUDIT_LOGS
- **Data Retention**: Minimum 7 years for PAYMENTS
- **Encryption**: Sensitive fields encrypted
- **Backup**: Daily encrypted backups

---

## 🚀 Performance Tuning

### Query Optimization
- Indexed foreign keys
- Composite indexes for common queries
- Pagination for large result sets

### Connection Pooling
- HikariCP configuration
- Min pool size: 5
- Max pool size: 20
- Connection timeout: 30 seconds

### Table Partitioning (Future)
- Partition AUDIT_LOGS by month
- Partition APPOINTMENTS by year
- Improves query performance on large tables

---

**Last Updated:** January 2025
