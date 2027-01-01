# 📐 System Architecture - Healthcare Management System

> **Historical proposal, not current implementation.** Most components and
> security controls described below do not exist. See the [README](../README.md)
> for current functionality. Do not use this design for real patient data.

Complete system architecture, design patterns, and technical decisions.

---

## 🏛️ Architecture Overview

```
┌─────────────────────────────────────────────────────────────────┐
│                        CLIENT LAYER                              │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐           │
│  │ Angular Web  │  │  Admin Panel │  │ Mobile App   │           │
│  │  (Port 4200) │  │  (Port 4201) │  │   (Future)   │           │
│  └──────────────┘  └──────────────┘  └──────────────┘           │
└──────────────┬───────────────────────────────────────┬───────────┘
               │       HTTPS/REST API (Port 8080)      │
┌──────────────▼───────────────────────────────────────▼───────────┐
│                      API GATEWAY LAYER                            │
│  ┌────────────────────────────────────────────────────────────┐  │
│  │ Spring Boot REST API with Spring Security & JWT           │  │
│  │ - Authentication & Authorization                          │  │
│  │ - Request Validation                                      │  │
│  │ - CORS Handling                                           │  │
│  │ - Error Handling                                          │  │
│  └────────────────────────────────────────────────────────────┘  │
└──────────────┬────────────────────────────────────────────────────┘
               │
┌──────────────▼────────────────────────────────────────────────────┐
│                    APPLICATION LAYER                              │
│  ┌─────────────────┐  ┌──────────────┐  ┌──────────────┐        │
│  │  Controllers    │  │  Services    │  │  DTOs        │        │
│  │  - Auth         │  │  - Business  │  │  - Request   │        │
│  │  - Patient      │  │    Logic     │  │  - Response  │        │
│  │  - Doctor       │  │  - Validation│  │              │        │
│  │  - Appointment  │  │              │  │              │        │
│  └─────────────────┘  └──────────────┘  └──────────────┘        │
└──────────────┬─────────────────────────────────────────────────────┘
               │
┌──────────────▼─────────────────────────────────────────────────────┐
│                    DATA ACCESS LAYER                               │
│  ┌────────────────────────────────────────────────────────────┐   │
│  │  Spring Data JPA Repositories                              │   │
│  │  - UserRepository          - PrescriptionRepository        │   │
│  │  - PatientRepository        - MedicalRecordRepository      │   │
│  │  - DoctorRepository         - PaymentRepository           │   │
│  │  - AppointmentRepository    - AuditLogRepository          │   │
│  └────────────────────────────────────────────────────────────┘   │
└──────────────┬───────────────────────────────────────────────────┘
               │
┌──────────────▼───────────────────────────────────────────────────┐
│                    DATABASE LAYER                                 │
│  ┌────────────────────────────────────────────────────────────┐  │
│  │ MySQL 8.0 Database                                         │  │
│  │ - Relational Schema                                        │  │
│  │ - Indexes on frequently queried columns                    │  │
│  │ - Foreign key constraints                                  │  │
│  │ - Audit trail tables                                       │  │
│  └────────────────────────────────────────────────────────────┘  │
└────────────────────────────────────────────────────────────────────┘
```

---

## 🔄 Request-Response Flow

```
CLIENT REQUEST
    ↓
┌─────────────────────┐
│  HTTP Interceptor   │  • Add JWT token to header
│  (Frontend)         │  • Add request ID for tracing
└──────────────┬──────┘
               ↓
┌─────────────────────┐
│  REST API Endpoint  │  • Receive request at /api/...
│  (Spring Controller)│  • Parse request parameters
└──────────────┬──────┘
               ↓
┌─────────────────────┐
│ JWT Authentication  │  • Validate token signature
│ Filter              │  • Check token expiration
└──────────────┬──────┘
               ↓
┌─────────────────────┐
│ Authorization       │  • Check user role/permissions
│ Aspect              │  • Verify access to resource
└──────────────┬──────┘
               ↓
┌─────────────────────┐
│ Request Validation  │  • Validate DTO fields
│ (Custom Validators) │  • Check business rules
└──────────────┬──────┘
               ↓
┌─────────────────────┐
│ Service Layer       │  • Execute business logic
│ (Business Logic)    │  • Call repository methods
└──────────────┬──────┘
               ↓
┌─────────────────────┐
│ Repository Layer    │  • Execute database queries
│ (Data Access)       │  • Return domain objects
└──────────────┬──────┘
               ↓
         DATABASE
               ↓
           RESPONSE
           (Reverse)
```

---

## 📦 Project Structure

### Backend Structure
```
healthcare-management-backend/
├── src/main/
│   ├── java/com/healthcare/
│   │   ├── config/                      # Spring configurations
│   │   │   ├── SecurityConfig.java      # JWT & Spring Security
│   │   │   ├── CorsConfig.java          # CORS configuration
│   │   │   └── JwtConfig.java           # JWT properties
│   │   │
│   │   ├── controller/                  # REST Controllers
│   │   │   ├── auth/
│   │   │   │   ├── AuthController.java
│   │   │   │   └── AuthenticationRequest.java
│   │   │   ├── patient/
│   │   │   │   ├── PatientController.java
│   │   │   │   └── PatientDTO.java
│   │   │   ├── doctor/
│   │   │   │   ├── DoctorController.java
│   │   │   │   └── DoctorDTO.java
│   │   │   ├── appointment/
│   │   │   │   ├── AppointmentController.java
│   │   │   │   └── AppointmentDTO.java
│   │   │   ├── prescription/
│   │   │   │   ├── PrescriptionController.java
│   │   │   │   └── PrescriptionDTO.java
│   │   │   ├── medical-record/
│   │   │   │   ├── MedicalRecordController.java
│   │   │   │   └── MedicalRecordDTO.java
│   │   │   ├── payment/
│   │   │   │   ├── PaymentController.java
│   │   │   │   └── PaymentDTO.java
│   │   │   └── report/
│   │   │       └── ReportController.java
│   │   │
│   │   ├── dto/                         # Data Transfer Objects
│   │   │   ├── auth/
│   │   │   ├── patient/
│   │   │   ├── doctor/
│   │   │   ├── appointment/
│   │   │   ├── prescription/
│   │   │   ├── medical-record/
│   │   │   ├── payment/
│   │   │   └── response/                # Generic response wrappers
│   │   │
│   │   ├── entity/                      # JPA Entities
│   │   │   ├── User.java
│   │   │   ├── Patient.java
│   │   │   ├── Doctor.java
│   │   │   ├── Appointment.java
│   │   │   ├── Prescription.java
│   │   │   ├── MedicalRecord.java
│   │   │   ├── Payment.java
│   │   │   ├── AuditLog.java
│   │   │   └── BaseEntity.java           # Common fields
│   │   │
│   │   ├── repository/                  # Spring Data JPA Repositories
│   │   │   ├── UserRepository.java
│   │   │   ├── PatientRepository.java
│   │   │   ├── DoctorRepository.java
│   │   │   ├── AppointmentRepository.java
│   │   │   ├── PrescriptionRepository.java
│   │   │   ├── MedicalRecordRepository.java
│   │   │   ├── PaymentRepository.java
│   │   │   └── AuditLogRepository.java
│   │   │
│   │   ├── service/                     # Business Logic Services
│   │   │   ├── auth/
│   │   │   │   ├── AuthService.java
│   │   │   │   ├── JwtTokenProvider.java
│   │   │   │   └── PasswordEncoderConfig.java
│   │   │   ├── patient/
│   │   │   │   ├── PatientService.java
│   │   │   │   └── PatientValidator.java
│   │   │   ├── doctor/
│   │   │   │   ├── DoctorService.java
│   │   │   │   └── AvailabilityService.java
│   │   │   ├── appointment/
│   │   │   │   ├── AppointmentService.java
│   │   │   │   └── AppointmentValidator.java
│   │   │   ├── prescription/
│   │   │   │   ├── PrescriptionService.java
│   │   │   │   └── PrescriptionValidator.java
│   │   │   ├── medical-record/
│   │   │   │   ├── MedicalRecordService.java
│   │   │   │   └── FileStorageService.java
│   │   │   ├── payment/
│   │   │   │   ├── PaymentService.java
│   │   │   │   ├── PaymentProcessor.java
│   │   │   │   └── RazorpayIntegration.java
│   │   │   ├── notification/
│   │   │   │   ├── EmailService.java
│   │   │   │   └── NotificationService.java
│   │   │   ├── audit/
│   │   │   │   └── AuditService.java
│   │   │   └── report/
│   │   │       ├── ReportService.java
│   │   │       └── ReportGenerator.java
│   │   │
│   │   ├── util/                        # Utility Classes
│   │   │   ├── exception/
│   │   │   │   ├── ResourceNotFoundException.java
│   │   │   │   ├── DuplicateResourceException.java
│   │   │   │   ├── InvalidOperationException.java
│   │   │   │   └── GlobalExceptionHandler.java
│   │   │   ├── validation/
│   │   │   │   ├── EmailValidator.java
│   │   │   │   ├── PhoneValidator.java
│   │   │   │   └── DateValidator.java
│   │   │   ├── constants/
│   │   │   │   ├── AppConstants.java
│   │   │   │   ├── ErrorMessages.java
│   │   │   │   └── SuccessMessages.java
│   │   │   ├── mapper/
│   │   │   │   ├── PatientMapper.java
│   │   │   │   ├── DoctorMapper.java
│   │   │   │   └── AppointmentMapper.java
│   │   │   └── helper/
│   │   │       ├── DateHelper.java
│   │   │       ├── FileHelper.java
│   │   │       └── ReportHelper.java
│   │   │
│   │   └── HealthcareManagementApplication.java
│   │
│   └── resources/
│       ├── application.yml
│       ├── application-dev.yml
│       ├── application-prod.yml
│       └── db/
│           └── migration/
│               ├── V1__Initial_Schema.sql
│               └── V2__Add_Audit_Tables.sql
│
└── pom.xml
```

### Frontend Structure
```
frontend/
├── src/
│   ├── app/
│   │   ├── auth/                        # Authentication feature
│   │   │   ├── components/
│   │   │   │   ├── login/
│   │   │   │   ├── register/
│   │   │   │   ├── forgot-password/
│   │   │   │   └── reset-password/
│   │   │   ├── services/
│   │   │   │   └── auth.service.ts
│   │   │   ├── guards/
│   │   │   │   ├── auth.guard.ts
│   │   │   │   └── role.guard.ts
│   │   │   ├── interceptors/
│   │   │   │   ├── jwt.interceptor.ts
│   │   │   │   └── error.interceptor.ts
│   │   │   └── models/
│   │   │       ├── login-request.ts
│   │   │       └── auth-response.ts
│   │   │
│   │   ├── patient/                    # Patient feature
│   │   │   ├── components/
│   │   │   │   ├── patient-dashboard/
│   │   │   │   ├── patient-profile/
│   │   │   │   ├── patient-list/
│   │   │   │   ├── patient-detail/
│   │   │   │   ├── medical-records/
│   │   │   │   └── prescriptions/
│   │   │   ├── services/
│   │   │   │   └── patient.service.ts
│   │   │   └── models/
│   │   │       └── patient.ts
│   │   │
│   │   ├── doctor/                     # Doctor feature
│   │   │   ├── components/
│   │   │   │   ├── doctor-dashboard/
│   │   │   │   ├── doctor-list/
│   │   │   │   ├── doctor-profile/
│   │   │   │   ├── availability-manager/
│   │   │   │   └── patient-list/
│   │   │   ├── services/
│   │   │   │   └── doctor.service.ts
│   │   │   └── models/
│   │   │       └── doctor.ts
│   │   │
│   │   ├── appointment/                # Appointment feature
│   │   │   ├── components/
│   │   │   │   ├── appointment-list/
│   │   │   │   ├── book-appointment/
│   │   │   │   ├── appointment-detail/
│   │   │   │   ├── reschedule/
│   │   │   │   └── cancel-dialog/
│   │   │   ├── services/
│   │   │   │   └── appointment.service.ts
│   │   │   └── models/
│   │   │       └── appointment.ts
│   │   │
│   │   ├── prescription/               # Prescription feature
│   │   │   ├── components/
│   │   │   │   ├── prescription-list/
│   │   │   │   ├── prescription-detail/
│   │   │   │   └── request-refill/
│   │   │   ├── services/
│   │   │   │   └── prescription.service.ts
│   │   │   └── models/
│   │   │       └── prescription.ts
│   │   │
│   │   ├── admin/                      # Admin feature
│   │   │   ├── components/
│   │   │   │   ├── admin-dashboard/
│   │   │   │   ├── user-management/
│   │   │   │   ├── system-settings/
│   │   │   │   └── audit-logs/
│   │   │   ├── services/
│   │   │   │   └── admin.service.ts
│   │   │   └── models/
│   │   │       └── admin-stats.ts
│   │   │
│   │   ├── shared/                     # Shared resources
│   │   │   ├── components/
│   │   │   │   ├── navbar/
│   │   │   │   ├── sidebar/
│   │   │   │   ├── footer/
│   │   │   │   ├── loading-spinner/
│   │   │   │   └── error-message/
│   │   │   ├── services/
│   │   │   │   ├── api.service.ts
│   │   │   │   ├── notification.service.ts
│   │   │   │   └── storage.service.ts
│   │   │   ├── models/
│   │   │   │   ├── user.ts
│   │   │   │   ├── api-response.ts
│   │   │   │   └── error.ts
│   │   │   └── pipes/
│   │   │       ├── date-format.pipe.ts
│   │   │       └── phone-format.pipe.ts
│   │   │
│   │   ├── app.component.ts
│   │   ├── app.component.html
│   │   ├── app-routing.module.ts
│   │   └── app.module.ts
│   │
│   ├── assets/
│   │   ├── images/
│   │   ├── styles/
│   │   └── data/
│   │
│   ├── environments/
│   │   ├── environment.ts
│   │   └── environment.prod.ts
│   │
│   └── main.ts
│
├── angular.json
├── tsconfig.json
└── package.json
```

---

## 🔐 Security Architecture

### Authentication Flow
```
USER LOGIN
    ↓
┌─────────────────────────┐
│ POST /auth/login        │
│ { email, password }     │
└────────────┬────────────┘
             ↓
┌─────────────────────────┐
│ Validate Credentials    │
│ - Find user by email    │
│ - Check password hash   │
└────────────┬────────────┘
             ↓
┌─────────────────────────┐
│ Generate JWT Tokens     │
│ - Access Token (24h)    │
│ - Refresh Token (7d)    │
└────────────┬────────────┘
             ↓
┌─────────────────────────┐
│ Return Tokens           │
│ { accessToken, ...  }   │
└────────────┬────────────┘
             ↓
         STORE IN
      LOCAL STORAGE
```

### JWT Token Structure
```
Header: { alg: "HS256", typ: "JWT" }
Payload: {
  sub: "user-id",
  email: "user@example.com",
  role: "PATIENT|DOCTOR|ADMIN",
  iat: 1234567890,
  exp: 1234654290
}
Signature: HMACSHA256(base64UrlEncode(header) + "." + base64UrlEncode(payload), secret)
```

### Authorization Flow
```
REQUEST WITH JWT
    ↓
┌─────────────────────────┐
│ JWT Authentication      │
│ Filter                  │
└────────────┬────────────┘
             ↓
┌─────────────────────────┐
│ - Validate signature    │
│ - Check expiration      │
│ - Extract claims        │
└────────────┬────────────┘
             ↓
         VALID?
        /      \
      YES       NO
       ↓         ↓
    PROCEED   401 UNAUTHORIZED
```

---

## 📊 Database Design

### Entity Relationships
```
USER (1:many) PATIENT
USER (1:many) DOCTOR
PATIENT (1:many) APPOINTMENT (many:1) DOCTOR
APPOINTMENT (1:many) PRESCRIPTION
PATIENT (1:many) MEDICAL_RECORD
PATIENT (1:many) PAYMENT
USER (1:many) AUDIT_LOG
```

### Key Entities

**Users**
- id (PK)
- email (UNIQUE)
- password (HASHED)
- firstName, lastName
- role (PATIENT, DOCTOR, ADMIN, NURSE)
- phone, dateOfBirth
- createdAt, updatedAt

**Patients**
- id (PK)
- userId (FK → User)
- medicalHistoryId
- bloodType, allergies
- emergencyContact
- createdAt, updatedAt

**Doctors**
- id (PK)
- userId (FK → User)
- licenseNumber (UNIQUE)
- specialization
- qualification, experience
- availableHours (JSON)
- createdAt, updatedAt

**Appointments**
- id (PK)
- patientId (FK → Patient)
- doctorId (FK → Doctor)
- appointmentDate
- status (SCHEDULED, CONFIRMED, IN_PROGRESS, COMPLETED, CANCELLED)
- notes, attachments
- createdAt, updatedAt

**Prescriptions**
- id (PK)
- appointmentId (FK → Appointment)
- doctorId (FK → Doctor)
- patientId (FK → Patient)
- medicationName, dosage, duration
- refillCount, refillsRemaining
- createdAt, updatedAt

**MedicalRecords**
- id (PK)
- patientId (FK → Patient)
- recordDate
- recordType (LAB_REPORT, IMAGING, TEST_RESULT, etc.)
- description, attachment
- createdAt, updatedAt

**Payments**
- id (PK)
- patientId (FK → Patient)
- appointmentId (FK → Appointment, nullable)
- amount
- status (PENDING, COMPLETED, FAILED)
- paymentMethod (CREDIT_CARD, DEBIT_CARD, UPI, etc.)
- transactionId
- createdAt, updatedAt

**AuditLogs**
- id (PK)
- userId (FK → User)
- action (CREATE, UPDATE, DELETE, etc.)
- entity (PATIENT, DOCTOR, etc.)
- entityId
- changes (JSON)
- timestamp

---

## 🏗️ Design Patterns Used

### 1. **MVC Pattern**
- Models: JPA Entities
- Views: Angular Components & HTML
- Controllers: Spring REST Controllers

### 2. **Repository Pattern**
- Data access abstraction
- Spring Data JPA repositories
- Query optimization

### 3. **Service Layer Pattern**
- Business logic encapsulation
- Transaction management
- Cross-cutting concerns

### 4. **DTO Pattern**
- API contract definition
- Request/response mapping
- Data validation

### 5. **Dependency Injection**
- Spring's @Autowired
- Loose coupling
- Easy testing

### 6. **Singleton Pattern**
- Spring beans
- Service instances
- Configuration classes

### 7. **Observer Pattern**
- RxJS Observables (Frontend)
- Event-driven updates
- Reactive programming

### 8. **Strategy Pattern**
- Payment processor abstraction
- Multiple payment methods
- Pluggable implementations

---

## 🔄 Data Flow Examples

### Create Appointment Flow
```
1. USER INTERACTION
   └─ Click "Book Appointment" button

2. FRONTEND
   ├─ Collect appointment details
   ├─ Validate form inputs
   ├─ Create AppointmentRequest DTO
   └─ POST /api/appointments

3. BACKEND - CONTROLLER
   ├─ Receive AppointmentRequest
   ├─ Validate token (JWT)
   ├─ Check authorization
   └─ Call AppointmentService.create()

4. BACKEND - SERVICE
   ├─ Validate business rules
   │  ├─ Check doctor availability
   │  ├─ Validate appointment date
   │  └─ Check patient exists
   ├─ Check for conflicts
   ├─ Create Appointment entity
   └─ Call appointmentRepository.save()

5. BACKEND - REPOSITORY
   ├─ Execute INSERT SQL
   ├─ Generate appointment ID
   └─ Return saved entity

6. BACKEND - SERVICE
   ├─ Send notification email
   ├─ Create audit log
   └─ Return AppointmentResponse DTO

7. BACKEND - CONTROLLER
   ├─ Wrap response with status
   └─ Return 201 CREATED

8. FRONTEND
   ├─ Receive response
   ├─ Update local state
   ├─ Show success message
   └─ Navigate to confirmation page
```

---

## 🚀 Scalability Considerations

### Database Optimization
- Indexes on frequently queried columns
- Pagination for large result sets
- Connection pooling (HikariCP)
- Query optimization

### Backend Scaling
- Stateless services
- Horizontal scaling ready
- Load balancing support
- Caching mechanisms

### Frontend Optimization
- Lazy loading of modules
- AOT compilation
- Tree-shaking
- Minification

### Infrastructure
- Docker containerization
- Kubernetes orchestration
- Auto-scaling policies
- Load balancing

---

## 📈 Monitoring & Logging

### Backend Logging
```
Levels: ERROR, WARN, INFO, DEBUG
File: logs/application.log
Pattern: [timestamp] [level] [logger] - message
Retention: 10 files, 10MB each
```

### Audit Logging
- All CRUD operations logged
- User tracking
- Change history
- Compliance reporting

### Metrics
- Response times
- Error rates
- Database query times
- User activity

---

## 🔄 Deployment Architecture

```
┌────────────────────────┐
│   GitHub Repository    │
└────────────┬───────────┘
             ↓
┌────────────────────────┐
│  GitHub Actions CI/CD  │
├────────────────────────┤
│ - Run tests            │
│ - Build artifacts      │
│ - Build Docker images  │
│ - Push to registry     │
└────────────┬───────────┘
             ↓
┌────────────────────────┐
│  Container Registry    │
│  (Docker Hub/ECR)      │
└────────────┬───────────┘
             ↓
┌────────────────────────┐
│  Kubernetes Cluster    │
├────────────────────────┤
│ - Frontend Pod         │
│ - Backend Pod          │
│ - MySQL Pod            │
│ - Services & Ingress   │
└────────────────────────┘
```

---

## 📚 Additional Resources

- [Spring Boot Documentation](https://spring.io/projects/spring-boot)
- [Angular Documentation](https://angular.io/docs)
- [MySQL Documentation](https://dev.mysql.com/doc/)
- [Kubernetes Documentation](https://kubernetes.io/docs/)
- [JWT Introduction](https://jwt.io/introduction)

---

**Last Updated:** January 2025
