# 🚀 Quick Start Guide - Healthcare Management System

Get the Healthcare Management System running in **5 minutes**!

---

## ✅ Prerequisites

Before starting, ensure you have:
- **Node.js 18+** ([Download](https://nodejs.org))
- **Java 17 JDK** ([Download](https://www.oracle.com/java/technologies/javase/jdk17-archive-downloads.html))
- **Maven 3.6+** ([Download](https://maven.apache.org/download.cgi))
- **MySQL 8.0+** ([Download](https://www.mysql.com/downloads/mysql/))
- **Git** ([Download](https://git-scm.com))

### Verify Installations
```bash
node --version          # Should be v18+
java -version          # Should be openjdk 17
mvn --version          # Should be 3.6+
mysql --version        # Should be 8.0+
```

---

## 📥 Step 1: Clone & Setup (1 minute)

```bash
# Clone repository
git clone https://github.com/yourusername/healthcare-management-system.git
cd healthcare-management-system

# Create database
mysql -u root -p
```

When prompted for password, enter your MySQL root password:
```sql
CREATE DATABASE healthcare_management CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
EXIT;
```

---

## 🔧 Step 2: Backend Setup (2 minutes)

```bash
cd backend/healthcare-management-backend

# Install dependencies
mvn clean install

# Start Spring Boot server
mvn spring-boot:run
```

**Expected Output:**
```
Tomcat started on port(s): 8080 (http)
Started HealthcareManagementApplication in X seconds
```

✅ Backend is running at: `http://localhost:8080/api`

**Leave this terminal running!** Open a new terminal for the next step.

---

## 🎨 Step 3: Frontend Setup (1.5 minutes)

Open a **new terminal**:

```bash
cd frontend

# Install dependencies
npm install

# Start Angular development server
ng serve
```

**Expected Output:**
```
Compiled successfully.
Listening on localhost:4200/...
```

✅ Frontend is running at: `http://localhost:4200`

---

## 🔐 Step 4: Login (0.5 minutes)

Open your browser and go to: **`http://localhost:4200`**

### Test Accounts

| Role | Email | Password |
|------|-------|----------|
| **Patient** | patient@example.com | password123 |
| **Doctor** | doctor@example.com | password123 |
| **Admin** | admin@example.com | password123 |

---

## 🎯 Next Steps

### Try These Features
- **Patient Dashboard**: View appointments and medical records
- **Doctor Dashboard**: Manage appointments and prescriptions
- **Admin Dashboard**: Manage users and system settings
- **Book Appointment**: Schedule with available doctors
- **View Prescriptions**: Check medication details

### Explore the Code
```
backend/healthcare-management-backend/
├── src/main/java/com/healthcare/
│   ├── controller/     # REST API endpoints
│   ├── service/        # Business logic
│   ├── entity/         # Database models
│   └── repository/     # Data access layer
│
frontend/src/app/
├── components/        # Angular components
├── services/         # API communication
├── guards/           # Route protection
└── models/           # TypeScript interfaces
```

---

## 📚 Documentation

- **[README.md](../README.md)** - Full project overview
- **[ARCHITECTURE.md](./ARCHITECTURE.md)** - System design
- **[API.md](./API.md)** - API endpoint reference
- **[DATABASE_SCHEMA.md](./DATABASE_SCHEMA.md)** - Database design
- **[DEPLOYMENT.md](./DEPLOYMENT.md)** - Production deployment

---

## 🛠️ Common Tasks

### Stop Services
```bash
# Stop Frontend (Ctrl+C in terminal)
# Stop Backend (Ctrl+C in terminal)

# Stop MySQL
mysql -u root -p
DROP DATABASE healthcare_management;
EXIT;
```

### View Logs
```bash
# Backend logs appear in terminal running Spring Boot
# Frontend logs appear in terminal running Angular

# MySQL logs
tail -f /usr/local/var/mysql/error.log  # macOS
tail -f /var/log/mysql/error.log        # Linux
```

### Reset Database
```bash
mysql -u root -p
DROP DATABASE healthcare_management;
CREATE DATABASE healthcare_management CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
EXIT;

# Restart backend - it will auto-create tables
mvn spring-boot:run
```

---

## 🔄 Database Schema

Tables automatically created:
- `users` - User accounts (Patient, Doctor, Admin)
- `patients` - Patient profiles
- `doctors` - Doctor profiles
- `appointments` - Appointment records
- `prescriptions` - Prescription records
- `medical_records` - Patient medical records
- `payments` - Payment transactions
- `audit_logs` - System audit trail

---

## 🐛 Troubleshooting

### Backend won't start
```bash
# Check if port 8080 is in use
lsof -i :8080
# Kill the process if needed
kill -9 <PID>

# Check MySQL connection
mysql -u root -p
```

### Frontend won't compile
```bash
# Clear node modules and reinstall
rm -rf node_modules package-lock.json
npm install
ng serve
```

### Database connection error
```bash
# Verify MySQL is running
mysql -u root -p
# Check connection string in application.yml
# Default: jdbc:mysql://localhost:3306/healthcare_management
```

### Port already in use
- **Backend (8080)**: `lsof -i :8080 | grep LISTEN`
- **Frontend (4200)**: `lsof -i :4200 | grep LISTEN`

---

## 💡 Tips

✅ **Keep terminals open** - One for backend, one for frontend  
✅ **Use browser DevTools** - F12 to inspect requests/responses  
✅ **Check network tab** - Monitor API calls  
✅ **MySQL GUI** - Use MySQL Workbench for easier database management  
✅ **VS Code Extensions** - Install Spring Boot Extension Pack, Angular Essentials

---

## 🚀 Ready for Development?

You're all set! Now explore the codebase:
- Modify components in `frontend/src/app/components`
- Update API endpoints in `backend/src/main/java/com/healthcare/controller`
- Test with provided test accounts

---

## 📞 Need Help?

- Check [README.md](../README.md) for overview
- Review [ARCHITECTURE.md](./ARCHITECTURE.md) for system design
- See [CONTRIBUTING.md](./CONTRIBUTING.md) for contribution guidelines
- File issues on GitHub

---

**Happy Coding! 🎉**
