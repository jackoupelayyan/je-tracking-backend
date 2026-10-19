# 📦 JE — Order Tracking (Backend API)

The official backend REST API service for the **JE** real-time order tracking platform. Built with **Kotlin**, **Spring Boot 3**, **Spring Security (JWT)**, and **Spring Data JPA** with **PostgreSQL**.

---

## 🌟 Capabilities

- 🔑 **Multi-Role Security (JWT)**:
  - Role-based authorization (`SUPER_ADMIN` and `ORG`).
  - Stateless authentication with bcrypt password hashing.
  - Automatic super admin account bootstrap on initial database migration.
- 📦 **Order Lifecycle & Tracking**:
  - Unique random tracking number generation (format: `TRK-XXXXXX`).
  - Order timeline logging with timestamps and location stops.
  - Granular order status updates (`PENDING`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`).
- 🏢 **Organization Management**:
  - Super admin endpoints to onboard and manage organizations.
  - Data isolation: organizations only have access to their own packages.
- 🌐 **Public Tracking**:
  - Lightweight, public REST endpoint for customer tracking queries without credentials.

---

## 🛠 Tech Stack

- **Language**: Kotlin 1.9 (JVM 17)
- **Framework**: Spring Boot 3.2.4
- **Security**: Spring Security + JJWT (0.12.5)
- **ORM / Persistence**: Spring Data JPA + Hibernate
- **Database**: PostgreSQL
- **Build Tool**: Gradle (Kotlin DSL)

---

## 🚀 Getting Started

### 1. Prerequisites
- [JDK 17+](https://adoptium.net/)
- [PostgreSQL](https://www.postgresql.org/) database server

### 2. Database Creation
Create a PostgreSQL database:
```sql
CREATE DATABASE ordertracker;
```

### 3. Configuration
Adjust your database credentials in `src/main/resources/application.yml`:
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/ordertracker
    username: postgres
    password: your_postgres_password
  jpa:
    hibernate:
      ddl-auto: update

app:
  jwt:
    secret: "your-very-long-secret-key-change-this-in-production-min-256-bits"
    expiration-ms: 86400000   # 24 hours
```

### 4. Running the Application
Using Gradle:
```bash
gradle bootRun
```
Or build the executable JAR:
```bash
gradle build -x test
java -jar build/libs/je-tracking-backend-0.0.1-SNAPSHOT.jar
```

The server will start on port `8080`.

> 💡 **Default Super Admin**:
> On first run, a default super admin is provisioned automatically:
> - **Username**: `superadmin`
> - **Password**: `admin123`
>
> *(Remember to update this in `DataInitializer.kt` for production)*

---

## 📡 API Reference

### Public Endpoints
| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/auth/login` | Authenticate and obtain JWT token |
| `GET` | `/api/track/{trackingNumber}` | Public customer tracking data & timeline |

### Organization Portal (`ROLE_ORG`)
| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/api/org/orders` | List shipments for authenticated org |
| `POST` | `/api/org/orders` | Create shipment & auto-generate tracking code |
| `POST` | `/api/org/orders/{id}/updates` | Post location/milestone update |
| `PATCH` | `/api/org/orders/{id}/status` | Update package delivery status |

### Super Admin (`ROLE_SUPER_ADMIN`)
| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/api/admin/orgs` | List registered organizations |
| `POST` | `/api/admin/orgs` | Register a new organization account |
| `DELETE` | `/api/admin/orgs/{id}` | De-provision an organization |
| `GET` | `/api/admin/orders` | View all platform shipments |

---

## 🖥 Frontend Repository

The React + TypeScript frontend for this backend is located at:
👉 **[je-tracking-frontend](https://github.com/jackoupelayyan/je-tracking-frontend)**
