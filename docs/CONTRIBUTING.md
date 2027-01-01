# 🤝 Contributing to Healthcare Management System

> **Historical proposal.** Many commands and tools below refer to components
> that do not yet exist. See the [README](../README.md) for the current setup.

Guidelines for contributing to the project.

---

## 📋 Before You Start

1. Fork the repository
2. Clone your fork locally
3. Create a new branch for your feature
4. Make your changes
5. Test thoroughly
6. Submit a Pull Request

---

## 🌳 Branch Naming Convention

```
feature/feature-name      # New features
bugfix/bug-description    # Bug fixes
docs/documentation-name   # Documentation
refactor/refactor-name    # Code refactoring
test/test-name           # Test additions
```

### Example
```bash
git checkout -b feature/patient-management
git checkout -b bugfix/appointment-scheduling-issue
git checkout -b docs/api-documentation
```

---

## 📝 Commit Message Convention

Use clear, descriptive commit messages following this format:

```
<type>(<scope>): <subject>

<body>

<footer>
```

### Types
- `feat`: New feature
- `fix`: Bug fix
- `docs`: Documentation only
- `style`: Code style changes (formatting, missing semicolons)
- `refactor`: Code refactoring without feature changes
- `perf`: Performance improvements
- `test`: Adding or updating tests
- `chore`: Maintenance tasks

### Examples
```bash
git commit -m "feat(patient): add patient registration endpoint"
git commit -m "fix(appointment): prevent overbooking of doctor slots"
git commit -m "docs(api): update API documentation for patients"
git commit -m "refactor(auth): simplify JWT token validation"
git commit -m "test(prescription): add unit tests for prescription service"
```

---

## 📁 Pull Request Process

### Step 1: Create Feature Branch
```bash
git checkout -b feature/your-feature-name
```

### Step 2: Make Changes
- Keep changes focused on one feature/fix
- Update documentation as needed
- Add tests for new functionality
- Run linter and formatter

### Step 3: Commit Changes
```bash
git add .
git commit -m "feat(module): description of changes"
git push origin feature/your-feature-name
```

### Step 4: Create Pull Request
- Use clear title describing the change
- Fill in the PR template completely
- Link related issues
- Add screenshots for UI changes
- Request review from maintainers

### Step 5: Code Review
- Address review comments
- Update code as suggested
- Push additional commits for changes
- Don't force push (preserves review history)

### Step 6: Merge
- Ensure all checks pass
- Ensure branch is up to date with main
- Squash commits if needed
- Use "Squash and merge" for clean history

---

## 🧪 Testing Requirements

### Backend Testing
```bash
# Run unit tests
mvn test

# Run specific test class
mvn test -Dtest=PatientServiceTest

# Generate coverage report
mvn clean test jacoco:report
```

### Frontend Testing
```bash
# Run unit tests
ng test

# Run specific test file
ng test --include='**/patient.service.spec.ts'

# Generate coverage report
ng test --code-coverage
```

### Integration Testing
```bash
# Docker Compose
docker-compose -f docker/docker-compose.yml up
# Run integration tests

# Kubernetes
kubectl apply -f k8s/
# Run e2e tests
```

### Test Coverage Requirements
- Minimum 80% code coverage
- All public methods must be tested
- Edge cases should be tested
- Error paths must be tested

---

## 🎨 Code Style Guide

### Java Code Style
```java
// Class naming
public class PatientService { }

// Method naming
public Patient createPatient(CreatePatientRequest request) { }

// Variable naming
private String firstName;
private List<Appointment> appointments;

// Indentation: 4 spaces
// Line length: Max 120 characters
// Use meaningful variable names

// Javadoc for public methods
/**
 * Creates a new patient in the system.
 * 
 * @param request the patient creation request
 * @return the created patient entity
 * @throws DuplicateResourceException if patient email already exists
 */
public Patient createPatient(CreatePatientRequest request) {
  // Implementation
}
```

### TypeScript/Angular Code Style
```typescript
// Interface naming
export interface Patient {
  id: number;
  firstName: string;
  lastName: string;
}

// Class naming
export class PatientService {
  constructor(private http: HttpClient) {}
}

// Method naming
public getPatient(id: number): Observable<Patient> {
  // Implementation
}

// Variable naming
private patients: Patient[] = [];
private readonly apiUrl = 'http://localhost:8080/api';

// Use strict typing (avoid any)
// Use const for immutable values
// Use arrow functions
// Indentation: 2 spaces
```

### SQL Code Style
```sql
-- Table naming
CREATE TABLE patients (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  first_name VARCHAR(100) NOT NULL,
  last_name VARCHAR(100) NOT NULL
);

-- Column naming: snake_case
-- Keywords: UPPERCASE
-- Indentation: 2 spaces
-- Max line length: 100 characters
```

---

## 🔍 Code Review Checklist

When reviewing code, check for:

### Functionality
- [ ] Code solves the stated problem
- [ ] No unintended side effects
- [ ] Error handling is appropriate
- [ ] Edge cases are handled

### Code Quality
- [ ] Follows style guide
- [ ] No code duplication
- [ ] Complexity is reasonable
- [ ] Variable names are clear

### Testing
- [ ] Tests are included
- [ ] Test coverage is adequate
- [ ] Tests pass locally
- [ ] No flaky tests

### Documentation
- [ ] Comments explain "why" not "what"
- [ ] Javadoc/JSDoc is present
- [ ] README is updated if needed
- [ ] API documentation is updated

### Performance
- [ ] No obvious performance issues
- [ ] Database queries are optimized
- [ ] No memory leaks
- [ ] No unnecessary API calls

### Security
- [ ] Input validation is present
- [ ] No sensitive data in logs
- [ ] No SQL injection vulnerabilities
- [ ] Authentication/authorization checks are in place

---

## 📚 Documentation Guidelines

### README.md
- Overview and key features
- Quick start instructions
- Technology stack
- Project structure
- Installation guide

### ARCHITECTURE.md
- System design and patterns
- Component relationships
- Data flow diagrams
- Technology choices and rationale

### API.md
- Endpoint documentation
- Request/response examples
- Error codes and messages
- Authentication details

### Javadoc/JSDoc
```java
/**
 * Brief description of method.
 * 
 * Longer description if needed, explaining
 * implementation details and important behavior.
 * 
 * @param param1 description of param1
 * @param param2 description of param2
 * @return description of return value
 * @throws SomeException when this condition occurs
 */
public String method(String param1, int param2) {
  // Implementation
}
```

---

## 🚀 Getting Help

- **GitHub Issues**: File bugs and feature requests
- **Discussions**: Ask questions and discuss ideas
- **Email**: contact@healthcare-system.com
- **Documentation**: Check README and docs/ folder

---

## ⚖️ License

By contributing, you agree that your contributions will be licensed under the same license as the project.

---

## ❤️ Code of Conduct

Be respectful and professional in all interactions. We value:
- Inclusivity and diversity
- Constructive feedback
- Collaborative problem-solving
- Respect for different opinions

---

## 📈 Development Workflow

### Setup Development Environment
```bash
# Clone repository
git clone https://github.com/yourusername/healthcare-management-system.git
cd healthcare-management-system

# Create development branch
git checkout -b feature/your-feature

# Setup backend
cd backend/healthcare-management-backend
mvn clean install

# Setup frontend
cd ../../frontend
npm install

# Start services
# Terminal 1: mvn spring-boot:run
# Terminal 2: ng serve
```

### Local Testing
```bash
# Backend tests
mvn test

# Frontend tests
ng test

# Integration tests
docker-compose up -d
# Run Postman tests or Cypress e2e tests
docker-compose down
```

### Before Submitting PR
```bash
# Update from main
git fetch origin
git rebase origin/main

# Run all tests
mvn clean test
ng test

# Check code quality
mvn sonar:sonar
ng lint

# Commit and push
git push origin feature/your-feature
```

---

## 🎓 Learning Resources

- **Spring Boot**: https://spring.io/projects/spring-boot
- **Angular**: https://angular.io
- **MySQL**: https://dev.mysql.com/doc/
- **Docker**: https://docs.docker.com/
- **Kubernetes**: https://kubernetes.io/docs/

---

## 🏆 Recognition

Contributors will be:
- Listed in CONTRIBUTORS.md
- Credited in release notes
- Recognized in project documentation

---

**Thank you for contributing! 🙏**

Together we're building better healthcare software.
