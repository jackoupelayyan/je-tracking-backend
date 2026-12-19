# 📦 JE — Order Tracking (Backend API)

The REST API for the **JE** real-time order tracking platform. Built with **Kotlin**, **Spring Boot 3**, **Spring Security (JWT)** and **Spring Data JPA** on **PostgreSQL** (or H2 for quick local runs).

Frontend: 👉 **[je-tracking-frontend](https://github.com/jackoupelayyan/je-tracking-frontend)**

---

## 🌟 Capabilities

- 👥 **Companies with many employees** — every person has their own login:

  | Role | Can do |
  |---|---|
  | `SUPER_ADMIN` | Manage companies; reset passwords or switch off any employee account |
  | `ORG_ADMIN` | Everything below, plus add / edit / deactivate / remove employees and edit the company profile |
  | `DISPATCHER` | Create, edit, delete and assign orders; post updates and internal notes |
  | `DRIVER` | See only orders assigned to them; post updates and internal notes on those |

  - A company can have **several admins**; it always keeps at least one active admin.
  - **Teams** inside a company (regions, shifts, departments). People can be in several teams; orders can be given to a team and filtered by it.
  - Assign orders to employees; per-employee stats (active, delivered, updates posted, last sign-in, teams).
  - Internal notes and assignment changes stay inside the company — never on the public page.
  - Activity feed of who did what.
- 💬 **Internal chat** — a company-wide *General* channel, one channel per team (members + company admins), and private direct messages between two employees. Unread counts, history paging, delete own messages (admins: any). Clients poll every few seconds; nothing is ever visible to customers.
- 🔑 **Security**
  - Stateless JWT, bcrypt passwords. Every request re-checks that the account still exists and is active, and reads the role from the database, so deactivating someone or changing their role takes effect immediately.
  - Users can change their own password; the super admin can reset any organization's password.
  - Clear JSON errors with the right status codes (400 validation, 401 sign-in, 403 role, 404, 409 duplicate).
- 📦 **Orders**
  - Readable tracking numbers (`TRK-XXXXXXXX`, no look-alike characters like 0/O, 1/I), generated with `SecureRandom`.
  - Customer phone + email, estimated delivery date, description.
  - Create, edit, delete; search (`q`) and status filters.
  - Post a timeline update **and** change status in one call; every status change is logged on the timeline automatically.
  - Per-organization stats (counts by status, created / delivered in the last 7 days).
- 🌐 **Public tracking** — no login. For privacy it **never returns the customer's phone or email**, internal notes or employee names, and shortens the name ("John D.").
- 🏢 **Super admin** — create companies (with their first admin account), edit / delete them, see their employees, platform-wide stats and orders.

> **Upgrading an existing database:** on first start, each old company login is turned into that company's `ORG_ADMIN` employee account with the **same username and password**, and the old super admin login is kept. Nothing to do by hand.

---

## 🚀 Getting started

Requires **JDK 17+**. The Gradle wrapper is included, so no Gradle install is needed.

### Which database?

| Mode | Database | Where the data lives |
|---|---|---|
| `dev` profile (quick start) | **H2**, built into the app | the file `./data/ordertracker.mv.db` — nothing to install |
| default | **PostgreSQL** | your PostgreSQL server (`DB_URL`) — recommended for real use |

Tables are created and updated automatically on start (`ddl-auto: update`) in both modes. To move from H2 to PostgreSQL, start against PostgreSQL and re-create your companies (there is no automatic data copy between the two).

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
Integration tests (in-memory H2) cover the order lifecycle, public privacy rules, cross-company isolation, employee roles and assignment, internal notes, teams and chat permissions, keeping a company admin, validation / auth errors, password change and access revocation.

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
| GET / PUT | `/api/auth/me` | signed in | Current account / edit own name, email, phone |
| GET | `/api/track/{trackingNumber}` | public | Public order view (no contact details) |
| GET | `/api/org/stats` | employee | Counts by status, last-7-day activity, unassigned |
| GET | `/api/org/activity?limit=` | employee | Latest timeline entries with authors |
| GET | `/api/org/orders?status=&q=&assignee=` | employee | `assignee` = `me`, `unassigned` or an employee id. Drivers always get only their own |
| POST | `/api/org/orders` | admin, dispatcher | Create order (`assignedToId` optional) |
| GET | `/api/org/orders/{id}` | employee | Read order |
| PUT / DELETE | `/api/org/orders/{id}` | admin, dispatcher | Edit / delete order |
| PATCH | `/api/org/orders/{id}/assign` | admin, dispatcher | `{userId}` (null to unassign) |
| POST | `/api/org/orders/{id}/updates` | employee | `{message,location?,status?,internalNote?}` |
| PATCH | `/api/org/orders/{id}/status` | employee | `{status,message?,location?}` — also logged on the timeline |
| GET | `/api/org/team` | employee | Employees with stats |
| POST | `/api/org/team` | admin | `{fullName,username,password,role,email?,phone?}` |
| PUT / DELETE | `/api/org/team/{id}` | admin | Edit (incl. `role`, `active`) / remove (their orders are kept, unassigned) |
| PATCH | `/api/org/team/{id}/password` | admin | `{newPassword}` |
| GET / PUT | `/api/org/company` | employee / admin | Company profile |
| GET | `/api/org/teams` | employee | Teams with members |
| POST / PUT / DELETE | `/api/org/teams[/{id}]` | admin | `{name,description?,memberIds}`; deleting keeps orders, removes the team chat |
| GET | `/api/org/chat/channels` | employee | Channels you can see, with unread count and last message |
| POST | `/api/org/chat/direct` | employee | `{userId}` → open (or create) a private conversation |
| GET | `/api/org/chat/channels/{id}/messages?after=&before=&limit=` | employee | Newest page; `before` for history; `after` to poll |
| POST | `/api/org/chat/channels/{id}/messages` | employee | `{body}` (max 4000 chars) |
| POST | `/api/org/chat/channels/{id}/read` | employee | Mark as read |
| DELETE | `/api/org/chat/messages/{id}` | author / admin | Delete a message |
| GET | `/api/admin/stats` | SUPER_ADMIN | Platform stats |
| GET / POST | `/api/admin/orgs` | SUPER_ADMIN | List / create companies (`adminFullName`, `adminUsername`, `adminPassword` for the first admin) |
| PUT / DELETE | `/api/admin/orgs/{id}` | SUPER_ADMIN | Edit / delete (with its orders and employees) |
| GET / POST | `/api/admin/orgs/{id}/users` | SUPER_ADMIN | A company's employees / add one (e.g. another admin) |
| PATCH | `/api/admin/users/{id}/password` · `/active` | SUPER_ADMIN | `{newPassword}` · `{active}` |
| GET | `/api/admin/orders?status=&q=` | SUPER_ADMIN | All orders |

Another company's order — or, for a driver, an order not assigned to them — answers **404** (not 403), so ids can't be probed.

---

## 🛠 Tech stack
Kotlin 1.9 (JVM 17) · Spring Boot 3.2 · Spring Security + JJWT 0.12 · Spring Data JPA / Hibernate · PostgreSQL / H2 · Gradle (Kotlin DSL)
