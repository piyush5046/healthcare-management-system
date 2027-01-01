# 🐳 Deployment Guide - Healthcare Management System

> **Historical proposal, not an operational deployment guide.** The examples
> below are untested and contain insecure development credentials and missing
> components. Do not use them. See the [README](../README.md) for current setup.

Complete deployment procedures for Docker, Docker Compose, and Kubernetes.

---

## 📋 Deployment Overview

| Environment | Stack | Orchestration | Scaling |
|-------------|-------|---------------|---------|
| **Local Development** | Docker Compose | Docker Compose | Manual |
| **Staging** | Docker + Kubernetes | Kubernetes | Manual |
| **Production** | Docker + Kubernetes | Kubernetes + Helm | Auto-scaling |

---

## 🚀 Local Development with Docker Compose

### Prerequisites
- Docker 20.10+
- Docker Compose 2.0+

### Step 1: Create docker-compose.yml
```yaml
version: '3.8'

services:
  # MySQL Database
  mysql:
    image: mysql:8.0
    container_name: healthcare-mysql
    environment:
      MYSQL_ROOT_PASSWORD: root
      MYSQL_DATABASE: healthcare_management
      MYSQL_USER: healthcare
      MYSQL_PASSWORD: healthcare123
    ports:
      - "3306:3306"
    volumes:
      - mysql_data:/var/lib/mysql
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "localhost"]
      timeout: 20s
      retries: 10
    networks:
      - healthcare-network

  # Backend Application
  backend:
    build:
      context: .
      dockerfile: docker/Dockerfile.backend
    container_name: healthcare-backend
    environment:
      SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/healthcare_management?useSSL=false&allowPublicKeyRetrieval=true
      SPRING_DATASOURCE_USERNAME: healthcare
      SPRING_DATASOURCE_PASSWORD: healthcare123
      SPRING_JPA_HIBERNATE_DDL_AUTO: update
      JWT_SECRET: your_jwt_secret_key_here_min_256_bits
      JWT_EXPIRATION: 86400000
      MAIL_HOST: smtp.gmail.com
      MAIL_PORT: 587
      MAIL_USERNAME: your_email@gmail.com
      MAIL_PASSWORD: your_app_password
    ports:
      - "8080:8080"
    depends_on:
      mysql:
        condition: service_healthy
    volumes:
      - ./logs:/app/logs
    healthcheck:
      test: ["CMD", "curl", "-f", "http://localhost:8080/api/health"]
      timeout: 20s
      retries: 10
    networks:
      - healthcare-network

  # Frontend Application
  frontend:
    build:
      context: ./frontend
      dockerfile: Dockerfile
    container_name: healthcare-frontend
    ports:
      - "80:80"
      - "443:443"
    environment:
      BACKEND_URL: http://backend:8080
    depends_on:
      - backend
    volumes:
      - ./frontend/nginx.conf:/etc/nginx/nginx.conf
    networks:
      - healthcare-network

volumes:
  mysql_data:
    driver: local

networks:
  healthcare-network:
    driver: bridge
```

### Step 2: Create Backend Dockerfile
```dockerfile
# docker/Dockerfile.backend

# Build Stage
FROM maven:3.8.1-openjdk-17-slim as builder

WORKDIR /app

# Copy pom.xml and source
COPY backend/healthcare-management-backend/pom.xml .
COPY backend/healthcare-management-backend/src ./src

# Build application
RUN mvn clean package -DskipTests

# Runtime Stage
FROM openjdk:17-slim

WORKDIR /app

# Copy JAR from builder
COPY --from=builder /app/target/*.jar application.jar

# Health check
HEALTHCHECK --interval=30s --timeout=10s --start-period=40s --retries=3 \
  CMD java -cp application.jar org.springframework.boot.loader.JarLauncher || exit 1

# Run application
ENTRYPOINT ["java", "-jar", "application.jar"]
```

### Step 3: Create Frontend Dockerfile
```dockerfile
# Dockerfile (in frontend directory)

# Build Stage
FROM node:18-alpine as builder

WORKDIR /app

COPY package*.json ./
RUN npm install

COPY . .
RUN npm run build

# Runtime Stage
FROM nginx:alpine

COPY --from=builder /app/dist/frontend /usr/share/nginx/html

COPY docker/nginx.conf /etc/nginx/nginx.conf

EXPOSE 80 443

CMD ["nginx", "-g", "daemon off;"]
```

### Step 4: Start Services
```bash
# Start all services
docker-compose -f docker/docker-compose.yml up -d

# View logs
docker-compose -f docker/docker-compose.yml logs -f backend

# Stop services
docker-compose -f docker/docker-compose.yml down

# Remove volumes
docker-compose -f docker/docker-compose.yml down -v
```

### Access Applications
- **Frontend**: http://localhost
- **Backend API**: http://localhost:8080/api
- **Database**: mysql://localhost:3306/healthcare_management

---

## ☸️ Kubernetes Deployment

### Prerequisites
- Kubernetes 1.20+
- kubectl configured
- Docker images pushed to registry

### Step 1: Create Namespace
```yaml
# k8s/namespace.yaml
apiVersion: v1
kind: Namespace
metadata:
  name: healthcare
  labels:
    name: healthcare
```

### Step 2: Create Secrets
```yaml
# k8s/secret.yaml
apiVersion: v1
kind: Secret
metadata:
  name: healthcare-secrets
  namespace: healthcare
type: Opaque
stringData:
  DB_PASSWORD: healthcare123
  JWT_SECRET: your_jwt_secret_key_here_min_256_bits
  MAIL_USERNAME: your_email@gmail.com
  MAIL_PASSWORD: your_app_password
  DOCKER_REGISTRY_URL: docker.io
  DOCKER_REGISTRY_USERNAME: your_dockerhub_username
  DOCKER_REGISTRY_PASSWORD: your_dockerhub_password
```

### Step 3: Create ConfigMap
```yaml
# k8s/configmap.yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: healthcare-config
  namespace: healthcare
data:
  SPRING_DATASOURCE_URL: "jdbc:mysql://mysql-service:3306/healthcare_management"
  SPRING_JPA_HIBERNATE_DDL_AUTO: "update"
  SERVER_PORT: "8080"
  LOGGING_LEVEL: "INFO"
  MAIL_HOST: "smtp.gmail.com"
  MAIL_PORT: "587"
```

### Step 4: Create MySQL Deployment
```yaml
# k8s/mysql-deployment.yaml
apiVersion: v1
kind: PersistentVolumeClaim
metadata:
  name: mysql-pvc
  namespace: healthcare
spec:
  accessModes:
    - ReadWriteOnce
  resources:
    requests:
      storage: 10Gi

---

apiVersion: apps/v1
kind: Deployment
metadata:
  name: mysql
  namespace: healthcare
spec:
  replicas: 1
  selector:
    matchLabels:
      app: mysql
  template:
    metadata:
      labels:
        app: mysql
    spec:
      containers:
      - name: mysql
        image: mysql:8.0
        ports:
        - containerPort: 3306
        env:
        - name: MYSQL_ROOT_PASSWORD
          valueFrom:
            secretKeyRef:
              name: healthcare-secrets
              key: DB_PASSWORD
        - name: MYSQL_DATABASE
          value: "healthcare_management"
        volumeMounts:
        - name: mysql-storage
          mountPath: /var/lib/mysql
        resources:
          requests:
            memory: "512Mi"
            cpu: "250m"
          limits:
            memory: "1Gi"
            cpu: "500m"
      volumes:
      - name: mysql-storage
        persistentVolumeClaim:
          claimName: mysql-pvc

---

apiVersion: v1
kind: Service
metadata:
  name: mysql-service
  namespace: healthcare
spec:
  selector:
    app: mysql
  ports:
  - protocol: TCP
    port: 3306
    targetPort: 3306
  type: ClusterIP
```

### Step 5: Create Backend Deployment
```yaml
# k8s/backend-deployment.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: healthcare-backend
  namespace: healthcare
spec:
  replicas: 3
  strategy:
    type: RollingUpdate
    rollingUpdate:
      maxSurge: 1
      maxUnavailable: 1
  selector:
    matchLabels:
      app: healthcare-backend
  template:
    metadata:
      labels:
        app: healthcare-backend
    spec:
      containers:
      - name: backend
        image: your-registry/healthcare-backend:latest
        imagePullPolicy: Always
        ports:
        - containerPort: 8080
        env:
        - name: SPRING_DATASOURCE_URL
          valueFrom:
            configMapKeyRef:
              name: healthcare-config
              key: SPRING_DATASOURCE_URL
        - name: SPRING_DATASOURCE_PASSWORD
          valueFrom:
            secretKeyRef:
              name: healthcare-secrets
              key: DB_PASSWORD
        - name: JWT_SECRET
          valueFrom:
            secretKeyRef:
              name: healthcare-secrets
              key: JWT_SECRET
        resources:
          requests:
            memory: "512Mi"
            cpu: "250m"
          limits:
            memory: "1Gi"
            cpu: "500m"
        livenessProbe:
          httpGet:
            path: /api/health
            port: 8080
          initialDelaySeconds: 30
          periodSeconds: 10
        readinessProbe:
          httpGet:
            path: /api/health
            port: 8080
          initialDelaySeconds: 5
          periodSeconds: 5

---

apiVersion: v1
kind: Service
metadata:
  name: backend-service
  namespace: healthcare
spec:
  selector:
    app: healthcare-backend
  ports:
  - protocol: TCP
    port: 8080
    targetPort: 8080
  type: ClusterIP

---

apiVersion: autoscaling.k8s.io/v2
kind: HorizontalPodAutoscaler
metadata:
  name: backend-hpa
  namespace: healthcare
spec:
  scaleTargetRef:
    apiVersion: apps/v1
    kind: Deployment
    name: healthcare-backend
  minReplicas: 2
  maxReplicas: 5
  metrics:
  - type: Resource
    resource:
      name: cpu
      target:
        type: Utilization
        averageUtilization: 70
```

### Step 6: Create Frontend Deployment
```yaml
# k8s/frontend-deployment.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: healthcare-frontend
  namespace: healthcare
spec:
  replicas: 2
  selector:
    matchLabels:
      app: healthcare-frontend
  template:
    metadata:
      labels:
        app: healthcare-frontend
    spec:
      containers:
      - name: frontend
        image: your-registry/healthcare-frontend:latest
        imagePullPolicy: Always
        ports:
        - containerPort: 80
        resources:
          requests:
            memory: "256Mi"
            cpu: "100m"
          limits:
            memory: "512Mi"
            cpu: "250m"
        livenessProbe:
          httpGet:
            path: /
            port: 80
          initialDelaySeconds: 10
          periodSeconds: 10
        readinessProbe:
          httpGet:
            path: /
            port: 80
          initialDelaySeconds: 5
          periodSeconds: 5

---

apiVersion: v1
kind: Service
metadata:
  name: frontend-service
  namespace: healthcare
spec:
  selector:
    app: healthcare-frontend
  ports:
  - protocol: TCP
    port: 80
    targetPort: 80
  type: LoadBalancer
```

### Step 7: Create Ingress
```yaml
# k8s/ingress.yaml
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: healthcare-ingress
  namespace: healthcare
  annotations:
    cert-manager.io/cluster-issuer: "letsencrypt-prod"
spec:
  ingressClassName: nginx
  tls:
  - hosts:
    - healthcare.example.com
    secretName: healthcare-tls
  rules:
  - host: healthcare.example.com
    http:
      paths:
      - path: /
        pathType: Prefix
        backend:
          service:
            name: frontend-service
            port:
              number: 80
      - path: /api
        pathType: Prefix
        backend:
          service:
            name: backend-service
            port:
              number: 8080
```

### Step 8: Deploy to Kubernetes
```bash
# Create namespace
kubectl apply -f k8s/namespace.yaml

# Create secrets and config
kubectl apply -f k8s/secret.yaml
kubectl apply -f k8s/configmap.yaml

# Deploy database
kubectl apply -f k8s/mysql-deployment.yaml

# Wait for MySQL to be ready
kubectl wait --for=condition=ready pod -l app=mysql -n healthcare --timeout=300s

# Deploy backend
kubectl apply -f k8s/backend-deployment.yaml

# Deploy frontend
kubectl apply -f k8s/frontend-deployment.yaml

# Create ingress
kubectl apply -f k8s/ingress.yaml

# Verify deployment
kubectl get pods -n healthcare
kubectl get svc -n healthcare
kubectl get ingress -n healthcare
```

### Step 9: Verify Deployment
```bash
# Check pod status
kubectl get pods -n healthcare

# Check service status
kubectl get svc -n healthcare

# View logs
kubectl logs -n healthcare deployment/healthcare-backend -f

# Port forward (if needed)
kubectl port-forward -n healthcare svc/backend-service 8080:8080
kubectl port-forward -n healthcare svc/frontend-service 80:80
```

---

## 🔄 Continuous Deployment (CI/CD)

### GitHub Actions Workflow
```yaml
# .github/workflows/deploy.yml
name: Deploy to Kubernetes

on:
  push:
    branches: [ main ]
  pull_request:
    branches: [ main ]

jobs:
  build-and-deploy:
    runs-on: ubuntu-latest

    steps:
    - uses: actions/checkout@v3

    - name: Build Backend Image
      run: |
        docker build -f docker/Dockerfile.backend -t ${{ secrets.DOCKER_REGISTRY }}/healthcare-backend:${{ github.sha }} .
        docker push ${{ secrets.DOCKER_REGISTRY }}/healthcare-backend:${{ github.sha }}

    - name: Build Frontend Image
      run: |
        docker build -f frontend/Dockerfile -t ${{ secrets.DOCKER_REGISTRY }}/healthcare-frontend:${{ github.sha }} ./frontend
        docker push ${{ secrets.DOCKER_REGISTRY }}/healthcare-frontend:${{ github.sha }}

    - name: Update Kubernetes
      env:
        KUBECONFIG: ${{ secrets.KUBE_CONFIG }}
      run: |
        kubectl set image deployment/healthcare-backend \
          backend=${{ secrets.DOCKER_REGISTRY }}/healthcare-backend:${{ github.sha }} \
          -n healthcare --record
        kubectl set image deployment/healthcare-frontend \
          frontend=${{ secrets.DOCKER_REGISTRY }}/healthcare-frontend:${{ github.sha }} \
          -n healthcare --record
```

---

## 📊 Monitoring & Logging

### Prometheus Monitoring
```yaml
# k8s/prometheus-config.yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: prometheus-config
  namespace: healthcare
data:
  prometheus.yml: |
    global:
      scrape_interval: 15s
    scrape_configs:
    - job_name: 'kubernetes-pods'
      kubernetes_sd_configs:
      - role: pod
        namespaces:
          names:
          - healthcare
```

### ELK Stack for Logging
- Elasticsearch: Central log storage
- Logstash: Log processing
- Kibana: Log visualization

---

## 🛠️ Troubleshooting

### Pod Crashes
```bash
# Check pod logs
kubectl logs <pod-name> -n healthcare

# Describe pod
kubectl describe pod <pod-name> -n healthcare

# Check events
kubectl get events -n healthcare
```

### Database Connection Issues
```bash
# Test MySQL connectivity
kubectl exec -it mysql-<pod-id> -n healthcare -- \
  mysql -u root -p$DB_PASSWORD -e "SHOW DATABASES;"
```

### Resource Issues
```bash
# Check resource usage
kubectl top nodes
kubectl top pods -n healthcare

# Increase resource limits
kubectl set resources deployment healthcare-backend \
  -n healthcare \
  --limits=cpu=1,memory=2Gi \
  --requests=cpu=500m,memory=1Gi
```

---

## 📈 Scaling

### Manual Scaling
```bash
# Scale backend replicas
kubectl scale deployment healthcare-backend --replicas=5 -n healthcare
```

### Auto-Scaling
- HPA already configured in backend-deployment.yaml
- Scales 2-5 replicas based on CPU utilization

---

## 🔐 Security Best Practices

✅ Use Kubernetes Secrets for sensitive data  
✅ Enable RBAC (Role-Based Access Control)  
✅ Use network policies for traffic control  
✅ Enable Pod Security Policies  
✅ Use TLS for all communications  
✅ Implement resource quotas  
✅ Regular security scanning of images  

---

## 🚀 Production Checklist

- [ ] Configure production database backup
- [ ] Set up monitoring and alerting
- [ ] Configure log aggregation
- [ ] Enable auto-scaling
- [ ] Set up CI/CD pipeline
- [ ] Configure TLS/SSL certificates
- [ ] Set up DNS and domain
- [ ] Load testing completed
- [ ] Security audit passed
- [ ] Backup and recovery tested

---

**Last Updated:** January 2025
