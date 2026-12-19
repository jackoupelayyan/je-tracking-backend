# 📦 JE — Order Tracking (Backend API)

The REST API for the **JE** real-time order tracking platform. Built with **Kotlin**, **Spring Boot 3**, **Spring Security (JWT)** and **Spring Data JPA** on **PostgreSQL** (or H2 for quick local runs).

Frontend: 👉 **[je-tracking-frontend](https://github.com/jackoupelayyan/je-tracking-frontend)**

---

## 🌟 Capabilities

- 🔑 **Security**
  - Roles `SUPER_ADMIN` and `ORG`, stateless JWT, bcrypt passwords.
  - Every request re-checks that the account still exists, so deleting an organization revokes its sessions immediately.
  - Users can change their own password; the super admin can reset any organization's password.
  - Clear JSON errors with the right status codes (400 validation, 401 sign-in, 403 role, 404, 409 duplicate).
- 📦 **Orders**
  - Readable tracking numbers (`TRK-XXXXXXXX`, no look-alike characters like 0/O, 1/I), generated with `SecureRandom`.
  - Customer phone + email, estimated delivery date, description.
  - Create, edit, delete; search (`q`) and status filters.
  - Post a timeline update **and** change status in one call; every status change is logged on the timeline automatically.
  - Per-organization stats (counts by status, created / delivered in the last 7 days).
- 🌐 **Public tracking** — no login. For privacy it **never returns the customer's phone or email**, and shortens the name ("John D.").
- 🏢 **Admin** — create / edit / delete organizations (with order counts), reset passwords, platform-wide stats and orders.

---

## 🚀 Getting started

Requires **JDK 17+**. The Gradle wrapper is included, so no Gradle install is needed.

### Option A — quickest: no database setup (H2, `dev` profile)
```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
```
Data is kept in `./data/`. The API starts on **http://localhost:8080**.

### Option B — PostgreSQL
```sql
CREATE DATABASE ordertracker;
```
```bash
DB_PASSWORD=your_postgres_password ./gradlew bootRun
```

### Configuration (environment variables)

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/ordertracker` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `postgres` / `yourpassword` | DB credentials |
| `JWT_SECRET` | dev value | **Set this in production** (≥ 32 characters) |
| `JWT_EXPIRATION_MS` | `86400000` | Session length (24 h) |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | `superadmin` / `admin123` | Super admin created on first start |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://127.0.0.1:5173` | Browser origins allowed to call the API directly |

> 💡 On first start a super admin is created (`superadmin` / `admin123` unless you set `ADMIN_*`). Sign in and change the password from the account menu.

### Tests
```bash
./gradlew test
```
Integration tests (in-memory H2) cover the order lifecycle, the public privacy rules, cross-organization isolation, validation / auth errors, password change and token revocation.

### Production JAR
```bash
./gradlew bootJar
java -jar build/libs/je-tracking-backend-0.0.1-SNAPSHOT.jar
```

---

## 📡 API

All bodies are JSON. Authenticated calls send `Authorization: Bearer <token>`.
Errors look like `{"status":400,"error":"Bad Request","message":"customerName: is required","fieldErrors":{...}}`.

| Method | Path | Who | Description |
|---|---|---|---|
| GET | `/api/health` | public | Health check |
| POST | `/api/auth/login` | public | `{username,password}` → `{token,role,orgName,username,expiresAt}` |
| POST | `/api/auth/change-password` | signed in | `{currentPassword,newPassword}` |
| GET | `/api/auth/me` | signed in | Current account |
| GET | `/api/track/{trackingNumber}` | public | Public order view (no contact details) |
| GET | `/api/org/stats` | ORG | Counts by status, last-7-day activity |
| GET | `/api/org/orders?status=&q=` | ORG | Own orders, newest first |
| POST | `/api/org/orders` | ORG | Create order |
| GET / PUT / DELETE | `/api/org/orders/{id}` | ORG | Read / edit / delete own order |
| POST | `/api/org/orders/{id}/updates` | ORG | `{message,location?,status?}` timeline update (+ optional status change) |
| PATCH | `/api/org/orders/{id}/status` | ORG | `{status,message?,location?}` — also logged on the timeline |
| GET | `/api/admin/stats` | SUPER_ADMIN | Platform stats |
| GET / POST | `/api/admin/orgs` | SUPER_ADMIN | List (with order counts) / create organizations |
| PUT / DELETE | `/api/admin/orgs/{id}` | SUPER_ADMIN | Edit name & contact email / delete (with its orders) |
| PATCH | `/api/admin/orgs/{id}/password` | SUPER_ADMIN | `{newPassword}` reset |
| GET | `/api/admin/orders?status=&q=` | SUPER_ADMIN | All orders |

Another organization's order id answers **404** (not 403), so ids can't be probed across organizations.

---

## 🛠 Tech stack
Kotlin 1.9 (JVM 17) · Spring Boot 3.2 · Spring Security + JJWT 0.12 · Spring Data JPA / Hibernate · PostgreSQL / H2 · Gradle (Kotlin DSL)
