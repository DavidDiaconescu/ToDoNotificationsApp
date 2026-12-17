# Baseline skeleton app

Contents: purpose · pinned versions · layout · backend endpoints · how identity works today · intentional security gaps · frontend · baseline tests · build and run · acceptance criteria

This is the application the skill is designed to be applied to: a small full-stack todo app in this repository (`backend/` + `frontend/`, git tag `v1-baseline`). It is **deliberately insecure**: plain-text passwords, no tokens, and identity taken from a client-controlled header. The skill's Implement mode fixes exactly that. Do not "half-fix" the baseline on `main`; apply the skill on its own branch (`jwt-auth`).

## Pinned versions

| Item | Version | Source |
|---|---|---|
| Java | 17 (tested with OpenJDK 17.0.18) | `<java.version>17</java.version>` in `backend/pom.xml`. Do not use Java 21+ language features |
| Maven | 3.10.2 via the Maven Wrapper (`./mvnw`) | `backend/.mvn/wrapper/maven-wrapper.properties` |
| Spring Boot | **4.2.0** (`spring-boot-starter-parent`) | Generated with Spring Initializr on 2026-12-16 |
| Spring Framework | 7.1.0 | Managed by Boot 4.2.0 |
| Hibernate ORM | 7.4.15.Final | Managed by Boot |
| H2 | 2.5.x, file mode | Managed by Boot |
| Jackson | 3.1.x (`tools.jackson`) for the app | Managed by Boot |
| Lombok | managed by Boot | Annotation processor configured in the compiler plugin |
| Node | 26 | Local toolchain |
| Vite | 8.4 | `frontend/package.json` (`^8.4.3`, installed 8.4.4) |
| React / React DOM | 19.3.1 | `frontend/package.json` |
| react-router-dom | 7.18.7 | `frontend/package.json` |
| TypeScript | 7.0.2 | `frontend/package.json` (`~7.0.2`) |
| Lint | oxlint 1.9x | `npm run lint` |

Added by the skill, **not** by the skeleton: `spring-boot-starter-security` (Spring Security 7.2.0), `io.jsonwebtoken:jjwt-*` 0.13.0, `spring-boot-starter-security-test`.

Backend dependencies in the skeleton (Boot 4 modular starters): `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-h2console`, `h2` (runtime), `lombok` (optional); tests: `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-validation-test`.

## Layout

```
.
├── AGENTS.md, README.md
├── .agents/skills/jwt-auth-spring-boot/      (this skill)
├── .claude/skills/jwt-auth-spring-boot  ->  ../../.agents/skills/jwt-auth-spring-boot   (symlink)
├── backend/                                  base package com.example.todo
│   ├── pom.xml, mvnw, .mvn/
│   └── src/
│       ├── main/java/com/example/todo/
│       │   ├── TodoApiApplication.java
│       │   ├── controller/  PublicController, AuthController, TodoController
│       │   ├── service/     AuthService, TodoService
│       │   ├── repository/  AppUserRepository, TodoRepository
│       │   ├── entity/      AppUser, Todo
│       │   ├── dto/         RegisterRequest, LoginRequest, LoginResponse, UserResponse, TodoRequest, TodoResponse (records)
│       │   └── exception/   GlobalExceptionHandler, NotFoundException, ConflictException, InvalidCredentialsException
│       ├── main/resources/application.properties
│       ├── test/java/com/example/todo/
│       │   ├── TodoApiApplicationTests.java
│       │   └── controller/  ApiTestSupport, PublicControllerTest, AuthControllerTest,
│       │                    TodoControllerTest, KnownVulnerabilitiesTest
│       └── test/resources/application-test.properties   (in-memory H2)
└── frontend/                                 Vite + React + TypeScript
    ├── vite.config.ts                        dev proxy /api -> http://localhost:8080 (BACKEND_URL overrides)
    └── src/
        ├── api.ts                            fetch helper; adds X-User-Id to todo requests
        ├── session.ts                        {userId, username} in localStorage
        ├── App.tsx, main.tsx, dates.ts, index.css
        ├── components/  ProtectedRoute, AuthLayout, Field, TodoForm, TodoItem
        └── pages/       LoginPage, RegisterPage, TodosPage
```

## Backend endpoints (baseline)

| Method and path | Header | Body | Success | Errors |
|---|---|---|---|---|
| `GET /api/public/ping` | | | 200 `{"status":"ok"}` | |
| `POST /api/auth/register` | | `{username, password}` | 201 `{id, username}` | 400 validation, 409 username taken |
| `POST /api/auth/login` | | `{username, password}` | 200 `{userId, username}`, **no token** | 400, 401 |
| `GET /api/todos` | `X-User-Id` | | 200 `[Todo]` | 400 missing header |
| `GET /api/todos/{id}` | `X-User-Id` | | 200 `Todo` | 400, 404 |
| `POST /api/todos` | `X-User-Id` | `{title, description?, dueDate?}` | 201 `Todo` | 400, 404 unknown user |
| `PUT /api/todos/{id}` | `X-User-Id` | `{title, description?, dueDate?, completed?}` | 200 `Todo` | 400, 404 |
| `PATCH /api/todos/{id}/toggle` | `X-User-Id` | | 200 `Todo` | 400, 404 |
| `DELETE /api/todos/{id}` | `X-User-Id` | | 204 | 400, 404 |

`Todo` = `{id, title, description, completed, dueDate (YYYY-MM-DD), createdAt, updatedAt}`. Validation: username 3 to 30 characters (`[A-Za-z0-9._-]`), password 4 to 100, title required and at most 100, description at most 500. All errors are RFC 9457 `application/problem+json` from `GlobalExceptionHandler` (400 adds an `errors` map of field to message). Another owner's todo returns 404.

## How identity works today

```java
// TodoController (baseline)
public static final String USER_HEADER = "X-User-Id";

@GetMapping
public List<TodoResponse> list(@RequestHeader(USER_HEADER) Long userId) {
    return todoService.list(userId);
}
```

`TodoService` scopes every query by `ownerId` (`findByOwnerIdOrderByCreatedAtDesc`, `findByIdAndOwnerId`), so ownership checks are correct; only the *source* of `ownerId` is wrong. The skill keeps `TodoService` unchanged and replaces the header with the verified principal.

`AuthService.login` compares `user.getPassword().equals(request.password())`; `register` saves the raw password. The `AppUser.password` column is `VARCHAR(100)`, wide enough for a 60-character BCrypt hash.

## Intentional security gaps (what the skill must fix)

1. **Plain-text passwords** in `app_users.password`.
2. **No authentication on `/api/todos`**: any request is accepted.
3. **Identity from the client-controlled `X-User-Id` header**: anyone can impersonate anyone:
   ```bash
   curl -s http://localhost:8080/api/todos -H 'X-User-Id: 2'          # reads user 2's todos
   curl -s -X DELETE http://localhost:8080/api/todos/3 -H 'X-User-Id: 2'   # 204
   ```
4. **No token or session expiry**: the browser "session" never expires.
5. **The login response grants nothing verifiable**: `{userId, username}` only; the route guard is client-side.
6. **H2 console exposed** at `/h2-console` (`spring.h2.console.enabled=true`), including all passwords.

Code comments mark these places with `INSECURE (intentional baseline)`; after applying the skill, `grep -rn "INSECURE" backend/src frontend/src` returns nothing (verified on the reference implementation).

## Frontend (baseline)

- `/login`, `/register`: forms with client-side validation; API ProblemDetail errors shown inline.
- `/todos`: client-only protected route; add form (title, description, due date); list with toggle, inline edit, delete with confirm; filters All / Active / Completed; sorted not-completed first, then by due date; overdue items highlighted.
- `session.ts` stores `{userId, username}` in `localStorage`; `api.ts` sends `X-User-Id` on todo requests; logout clears storage.
- The Vite dev server proxies `/api` to the backend, so CORS is not configured.

## Baseline tests (16, JUnit 5 + MockMvc, in-memory H2 via the `test` profile)

| Class | Tests |
|---|---|
| `TodoApiApplicationTests` | Context loads |
| `PublicControllerTest` | Ping returns 200 |
| `AuthControllerTest` (7) | Register 201 without password; duplicate 409; invalid 400 with field errors; login 200 without token; wrong password 401; unknown user 401; blank fields 400 |
| `TodoControllerTest` (6) | Create and list; get, update, toggle, delete; user A cannot see or modify B's todo (404); validation 400; **missing `X-User-Id` -> 400**; unknown todo 404 |
| `KnownVulnerabilitiesTest` | **`anyoneCanImpersonateAnotherUserByChangingHeader`**: passes on the baseline and documents the flaw |

The skill replaces `KnownVulnerabilitiesTest` with a test proving impersonation is impossible, removes the missing-header test, and switches the others to Bearer tokens (27 tests after the change).

## Build and run

```bash
cd backend && ./mvnw -q verify                 # 16 tests on the baseline
cd backend && ./mvnw spring-boot:run           # http://localhost:8080; data in backend/data/todo-db.mv.db
cd frontend && npm install && npm run dev      # http://localhost:5173
cd frontend && npm run build && npm run lint
```

If port 8080 is taken: `./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8081` and `BACKEND_URL=http://localhost:8081 npm run dev`. After applying the skill, export `JWT_SECRET` (or accept the logged dev-default warning) and delete `backend/data/` once, because existing plain-text passwords no longer match.

## Acceptance criteria for the skeleton

- [ ] `./mvnw -q verify` succeeds with Java 17 (16 tests, 0 failures)
- [ ] `npm run build` and `npm run lint` succeed
- [ ] `pom.xml` uses Spring Boot 4.2.0 and `spring-boot-starter-webmvc`
- [ ] No Spring Security, JWT, OAuth, session or password-hashing code or dependency on `main`
- [ ] All endpoints behave as in the table, including the impersonation curl
- [ ] `.gitignore` excludes `target/`, `node_modules/`, `dist/`, `data/`, `.idea/`, `*.iml`, `.DS_Store`
- [ ] README lists the known security gaps; the repository is public
