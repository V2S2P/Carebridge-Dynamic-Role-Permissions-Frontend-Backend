# Dynamic Role & Permission System — Refactoring Documentation

**Project:** Carebridge  
**Date:** 2026-05-14  
**Scope:** Full-stack — Java/Javalin backend + React/Vite frontend

---

## TL;DR

**One sentence:** Roles and permissions moved from hardcoded Java enums into the database, so an Admin can create roles and control which endpoints they can call — without touching code.

### Old flow

```
Developer adds "NURSE" to enum → edits 15 route files → recompiles → redeploys
User logs in → sees all nav links regardless of role → calls endpoint → Javalin checks hardcoded Set<Role>
```

### New flow

```
Admin opens /admin/roles → creates "NURSE" → grants it GET:/residents/ → done, live immediately
User logs in → backend returns their allowed endpoints → frontend caches them → only matching nav links appear
User hits a forbidden endpoint → gets 403 (stays logged in) instead of 401 (was logging them out)
```

### What changed at a glance

| | Before | After |
|---|---|---|
| Roles defined | Java enum (compile-time) | `roles` DB table (runtime) |
| Permissions defined | `Set.of(Role.X)` in route files | `endpoint_permissions` DB table |
| New role requires | Code change + redeploy | Admin UI click |
| Nav links | All shown to every user | Gated per permission |
| Wrong role response | `401` (logged user out) | `403` (stays logged in) |
| DB restart behaviour | Wiped all custom permissions | Preserved (`hbm2ddl = update`) |
| Frontend permission cache | None | `localStorage` — survives refresh |

---

## Overview

The system has three main moving parts that work together:

**1. Database** — Two new tables. `roles` holds role names. `endpoint_permissions` maps `(HTTP method, path, role)` — one row per "this role can call this endpoint."

**2. Backend gate** — `AccessController` runs as a `before`-filter on every request. It looks up the matched route in `PermissionService`'s in-memory cache (loaded from the DB). If the caller's JWT role is in the allowed set, the request continues. No role info lives in route files anymore.

**3. Frontend** — After login, `usePermissions` fetches the user's allowed endpoints once from `GET /auth/me/permissions` and stores them in `localStorage`. Every nav link and protected route checks `can(method, path)` against that set. ADMIN bypasses all checks via a hardcoded sentinel.

```
Admin UI (RoleManagementPage)
  │  POST /roles/permissions/  →  DB write  →  PermissionService.invalidate()
  │
  └──► next request reloads cache from DB — change is live immediately

User browser (usePermissions)
  │  GET /auth/me/permissions  →  [{method, path}, ...]
  │
  └──► stored in localStorage → can("GET", "/events/") → show/hide nav link
```

---

## Table of Contents

1. [Background & Motivation](#1-background--motivation)
2. [Before: The Static Role System](#2-before-the-static-role-system)
3. [After: The Dynamic Permission System](#3-after-the-dynamic-permission-system)
4. [Architecture Overview](#4-architecture-overview)
5. [New Classes & Files](#5-new-classes--files)
6. [Modified Classes & Files](#6-modified-classes--files)
7. [Database Changes](#7-database-changes)
8. [API Changes](#8-api-changes)
9. [Frontend Changes](#9-frontend-changes)
10. [Authentication & Authorization Flow](#10-authentication--authorization-flow)
11. [Bugs Fixed During This Refactoring](#11-bugs-fixed-during-this-refactoring)
12. [Design Decisions & Trade-offs](#12-design-decisions--trade-offs)

---

## 1. Background & Motivation

The original Carebridge backend used **static, hardcoded roles**. Roles were defined as a Java enum and wired directly into route definitions at compile time. If a new role was needed (e.g. `SECURITY`, `NURSE`, `PLANNER`), a developer had to:

1. Add the value to the enum
2. Edit every relevant route file to include the new role
3. Recompile and redeploy the backend

This made role management impossible for non-developers, created tight coupling between business logic and security policy, and could not support the product requirement of letting an **Admin user define and manage roles at runtime through the UI**.

The goal of this refactoring was to replace the hardcoded system with a **fully database-driven permission model** where:
- Roles are rows in a `roles` table
- Permissions (which role can call which endpoint) are rows in an `endpoint_permissions` table
- An Admin can create roles, delete roles, and assign or revoke endpoint access — all from the browser
- The frontend hides navigation links based on what the logged-in user is actually allowed to do

---

## 2. Before: The Static Role System

### 2.1 How roles were defined

Roles lived in a Java enum, typically something like:

```java
// Before — roles as a compile-time enum
public enum Role implements RouteRole {
    ADMIN, CAREWORKER, GUARDIAN, ANYONE
}
```

### 2.2 How routes were secured

Every route file explicitly listed which roles were allowed, hardcoded at write time:

```java
// Before — static role lists on every route
get("/residents/",    controller::getAll,    Set.of(Role.ADMIN, Role.CAREWORKER, Role.GUARDIAN));
post("/residents/",   controller::create,    Set.of(Role.ADMIN));
delete("/residents/{id}", controller::delete, Set.of(Role.ADMIN));
```

Javalin's built-in access manager called the `authorize()` method on every request and compared the token's role against the `Set<RouteRole>` attached to the matched route.

### 2.3 How the AccessController worked (before)

```java
// Before — Javalin's built-in roles() mechanism
public class AccessController implements AccessManager {
    @Override
    public void manage(Handler handler, Context ctx, Set<RouteRole> permittedRoles) throws Exception {
        if (permittedRoles.contains(Role.ANYONE)) {
            handler.handle(ctx);
            return;
        }
        String token = ctx.header("Authorization").substring("Bearer ".length());
        JwtUserDTO user = securityController.verifyToken(token);
        if (securityController.authorize(user, permittedRoles)) {
            ctx.attribute("user", user);
            handler.handle(ctx);
        } else {
            throw new UnauthorizedResponse("Forbidden");
        }
    }
}
```

### 2.4 Frontend (before)

- No permission checks existed in the frontend
- All navigation links were shown to every logged-in user
- `usePermissions.js` did not exist
- `RoleManagementPage.jsx` did not exist

### 2.5 Problems with the old system

| Problem | Impact |
|---|---|
| New roles require code changes + redeployment | Blocked product/admin from managing roles |
| All nav links visible to all users | Security UX issue — users saw links they couldn't use |
| Enum is closed — only developers can add roles | No runtime flexibility |
| Route-level `Set.of(Role.X)` scattered across 15+ route files | Hard to audit, easy to miss an endpoint |

---

## 3. After: The Dynamic Permission System

### 3.1 Core idea

Permissions are stored in the database as `(method, path, role)` triples. On every request, a Javalin `beforeHandler` (the `AccessController`) looks up the matched route in an **in-memory cache** that was loaded from the database. No role logic lives in route files anymore.

### 3.2 How roles are now defined

Roles are rows in the `roles` table. The Populator seeds the default roles on startup. An Admin can add new ones through the UI at any time.

### 3.3 How routes are now secured

Route files contain **no role information**:

```java
// After — routes declare nothing about who can call them
get("/residents/",    controller::getAll);
post("/residents/",   controller::create);
delete("/residents/{id}", controller::delete);
```

All access control is handled by the `AccessController.accessHandler()` before-handler registered globally.

### 3.4 Frontend (after)

- `usePermissions` hook fetches the logged-in user's allowed endpoints from `GET /auth/me/permissions`
- Result cached in `localStorage` — survives page refresh without a new network call
- Every navbar link and every protected route is gated with `can(method, path)`
- Admin users bypass all checks via a `__admin__` sentinel

---

## 4. Architecture Overview

### Request flow — after

```
HTTP Request
    │
    ▼
Javalin before-handler
    │
    ▼
AccessController.accessHandler()
    │
    ├─ Look up "METHOD:path" in PermissionService cache
    │       │
    │       ├─ null (no DB entry)  ──► 401 Unauthorized (fail-safe deny)
    │       │
    │       ├─ contains "ANYONE"   ──► pass through (public endpoint)
    │       │
    │       └─ contains role names ──► verify JWT, check user's role
    │               │
    │               ├─ missing/invalid token ──► 401 Unauthorized
    │               └─ wrong role            ──► 403 Forbidden
    │
    ▼
Route handler executes
```

### Permission cache lifecycle

```
Backend starts
    │
    ▼
Populator.seedRolesAndPermissions()
    │  seeds default (method, path, role) rows into DB
    │
    ▼
First request hits PermissionService.getRolesFor()
    │
    ▼
PermissionService.ensureLoaded() → reload() from DB
    │  builds Map<"METHOD:path", Set<roleName>>
    │
    ▼
Cache used for all subsequent requests
    │
    ▼
Admin adds/removes permission via RoleController
    │
    ▼
permissionService.invalidate()  ← called after every write
    │
    ▼
Next request triggers reload() from DB
```

### Frontend permission lifecycle

```
User logs in → JWT stored in localStorage
    │
    ▼
usePermissions() hook initialises
    │
    ├─ role === "ADMIN"? ──► set = {"__admin__"}, skip API call
    │
    ├─ localStorage has cached set for this role? ──► use it immediately
    │
    └─ no cache? ──► GET /auth/me/permissions
                        │
                        ▼
                    PermissionService.getPermissionsForRole(role)
                    returns [{ method, path }, ...]
                        │
                        ▼
                    save to localStorage as
                    { role, permissions: ["GET:/events/", ...] }
                        │
                        ▼
                    Set available to can(method, path)

User logs out → localStorage cleared (token, user, user_permissions)
```

---

## 5. New Classes & Files

### 5.1 Backend — New entities

#### `EndpointPermission.java`
**Package:** `com.carebridge.entities`  
**Table:** `endpoint_permissions`

A join record that binds a `(method, path)` pair to a `RoleEntity`. One row = one role is allowed to call one endpoint.

```java
@Entity
@Table(
    name = "endpoint_permissions",
    uniqueConstraints = @UniqueConstraint(name = "uq_ep_method_path_role",
        columnNames = {"method", "path", "role_id"})
)
public class EndpointPermission {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 10)
    private String method;   // always stored as uppercase ("GET", "POST", ...)

    @Column(nullable = false, length = 255)
    private String path;     // Javalin path template, e.g. "/residents/{id}"

    @ManyToOne(optional = false)
    @JoinColumn(name = "role_id")
    private RoleEntity role;
}
```

Key constraint: `uq_ep_method_path_role` prevents duplicate `(method, path, role)` combinations at the database level.

#### `RoleEntity.java`
**Package:** `com.carebridge.entities`  
**Table:** `roles`

A named role. Replaces the former Java enum. New roles can be created at runtime.

```java
@Entity
@Table(name = "roles",
    uniqueConstraints = @UniqueConstraint(name = "uq_roles_name", columnNames = "name"))
public class RoleEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;   // always stored as uppercase ("ADMIN", "CAREWORKER", ...)
}
```

---

### 5.2 Backend — New DAOs

#### `RoleEntityDAO.java`
**Package:** `com.carebridge.dao.impl`  
**Pattern:** Singleton

Handles all database operations for `RoleEntity`.

| Method | Description |
|---|---|
| `readAll()` | Returns all roles, ordered by name |
| `findByName(String name)` | Case-insensitive lookup by name; returns `null` if not found |
| `findById(Long id)` | Lookup by primary key |
| `create(String name)` | Creates new role; throws 409 if name already exists |
| `delete(Long id)` | Deletes role by id; throws 404 if not found |
| `findOrCreate(String name)` | Used by Populator — idempotent: returns existing or creates new |

#### `EndpointPermissionDAO.java`
**Package:** `com.carebridge.dao.impl`  
**Pattern:** Singleton

Handles all database operations for `EndpointPermission`.

| Method | Description |
|---|---|
| `readAll()` | Fetches all permissions with `JOIN FETCH ep.role` to avoid N+1 |
| `findById(Long id)` | Lookup by primary key |
| `create(String method, String path, RoleEntity role)` | Creates permission; throws 409 if duplicate |
| `delete(Long id)` | Deletes permission; throws 404 if not found |

---

### 5.3 Backend — New service

#### `PermissionService.java`
**Package:** `com.carebridge.services`  
**Pattern:** Singleton with volatile in-memory cache

The central component of the system. Holds a `Map<String, Set<String>>` in memory where:
- Key: `"METHOD:path"` (e.g. `"GET:/residents/"`)
- Value: set of role names allowed to call it (e.g. `{"ADMIN", "CAREWORKER", "GUARDIAN"}`)

```java
public class PermissionService {
    // "GET:/residents/" -> {"ADMIN", "CAREWORKER"}
    private volatile Map<String, Set<String>> cache = new HashMap<>();
    private volatile boolean loaded = false;

    // Returns null if no DB entry exists (used by AccessController for fail-safe deny)
    public Set<String> getRolesFor(String method, String path) { ... }

    // Returns all {method, path} pairs the given role can access (incl. ANYONE entries)
    public List<Map<String, String>> getPermissionsForRole(String role) { ... }

    // Called after any permission write to force a reload on the next request
    public synchronized void invalidate() { ... }

    // Lazy-loads from DB on first use; thread-safe
    private synchronized void ensureLoaded() { ... }
}
```

`invalidate()` is called by `RoleController` after every `addPermission` or `deletePermission` write, ensuring the cache stays consistent without requiring a backend restart.

---

### 5.4 Backend — New controller

#### `RoleController.java`
**Package:** `com.carebridge.controllers.impl`

Handles the admin UI's requests to manage roles and permissions. Always calls `permissionService.invalidate()` after writes.

| Method | HTTP | Path |
|---|---|---|
| `getAllRoles` | GET | `/roles/` |
| `createRole` | POST | `/roles/` |
| `deleteRole` | DELETE | `/roles/{id}` |
| `getAllPermissions` | GET | `/roles/permissions/` |
| `addPermission` | POST | `/roles/permissions/` |
| `deletePermission` | DELETE | `/roles/permissions/{id}` |

---

### 5.5 Backend — New route file

#### `RoleRoute.java`
**Package:** `com.carebridge.routes`

Registers `RoleController` handlers under the `/roles` path context.

```java
public EndpointGroup getRoutes() {
    return () -> {
        get("/",          controller::getAllRoles);
        post("/",         controller::createRole);
        delete("/{id}",   controller::deleteRole);

        path("/permissions", () -> {
            get("/",          controller::getAllPermissions);
            post("/",         controller::addPermission);
            delete("/{id}",   controller::deletePermission);
        });
    };
}
```

---

### 5.6 Backend — New DTO

#### `AddPermissionRequestDTO.java`
**Package:** `com.carebridge.dtos`

Request body for `POST /roles/permissions/`:

```java
public class AddPermissionRequestDTO {
    private String method;    // e.g. "GET"
    private String path;      // e.g. "/residents/"
    private String roleName;  // e.g. "SECURITY"
}
```

---

### 5.7 Frontend — New hook

#### `usePermissions.js`
**Path:** `src/hooks/usePermissions.js`

The core frontend piece. Returns a `can(method, path)` function that answers "is the currently logged-in user allowed to call this endpoint?"

**Key behaviors:**
- ADMIN is detected immediately from `localStorage` — returns `true` for every `can()` call without any API call
- For all other roles: calls `GET /auth/me/permissions` once, then caches the result in `localStorage` under key `user_permissions`
- On subsequent page loads the cache is read synchronously — no flash of hidden links
- If the user's role has changed since the last cache, the cache is invalidated automatically (role mismatch check)
- Returns `{ can, loaded }` — `loaded` is `false` only for the brief moment before the first API response arrives

```js
export function usePermissions() {
  const user = getCurrentUser();
  const role = user?.role?.toUpperCase() ?? null;

  const [permSet, setPermSet] = useState(() => {
    if (!role) return new Set();
    if (role === "ADMIN") return new Set(["__admin__"]);
    return loadFromStorage(role); // null if not cached yet
  });

  useEffect(() => {
    // ... fetch from API if not cached, skip if ADMIN
  }, [role]);

  function can(method, path) {
    if (!permSet) return false;
    if (permSet.has("__admin__")) return true;
    return permSet.has(`${method.toUpperCase()}:${path}`);
  }

  return { can, loaded: permSet !== null };
}

export function clearPermissionCache() {
  localStorage.removeItem("user_permissions");
}
```

---

### 5.8 Frontend — New page

#### `RoleManagementPage.jsx`
**Path:** `src/pages/RoleManagementPage.jsx`  
**Route:** `/admin/roles` (guarded: requires `POST:/roles/`)

The admin UI for managing roles and permissions. Two-column layout:

- **Left column** — existing roles as badges; form to create a new role
- **Right column** — full permissions table (method, path, role) with delete buttons; form to add a new permission (dropdown for HTTP method, text field for path, dropdown for role)

All HTTP methods are shown with color-coded Bootstrap badges (`GET=green`, `POST=blue`, `PUT=yellow`, `DELETE=red`).

---

## 6. Modified Classes & Files

### 6.1 Backend

#### `AccessController.java`
**Package:** `com.carebridge.controllers.security`

**Before:**
- Implemented Javalin's `AccessManager` interface (`manage(Handler, Context, Set<RouteRole>)`)
- Compared the user's JWT role against the `Set<RouteRole>` that each route was annotated with in the route file
- All failures (missing token AND wrong role) threw `UnauthorizedResponse` (HTTP 401)

**After:**
- Implements a custom `IAccessController` interface with `accessHandler(Context ctx)`
- Registered as a Javalin `before` filter, not as Javalin's `accessManager`
- Looks up the matched path in `PermissionService` instead of reading roles from the route annotation
- **Critically:** distinguishes between "not authenticated" (401) and "authenticated but wrong role" (403):

```java
// BEFORE — both cases were 401
if (!ok) {
    throw new UnauthorizedResponse("Forbidden. Required roles: " + allowed);
}

// AFTER — authenticated but wrong role is now 403
if (!ok) {
    throw new ForbiddenResponse("Forbidden. Required roles: " + allowed);
}
```

This distinction is what prevents logged-in users from being thrown out of the application when they hit an endpoint they don't have access to.

Full current implementation:

```java
public void accessHandler(Context ctx) {
    if ("OPTIONS".equalsIgnoreCase(ctx.method().toString())) return;

    String method = ctx.method().toString().toUpperCase();
    String path = ctx.matchedPath();  // WITHOUT /api prefix (context path is stripped)

    Set<String> allowed = permissionService.getRolesFor(method, path);

    if (allowed == null) {
        // No DB entry = fail-safe deny
        throw new UnauthorizedResponse("No permissions configured for: " + method + " " + path);
    }

    if (allowed.contains("ANYONE")) return;  // public endpoint

    String header = ctx.header("Authorization");
    if (header == null || !header.startsWith("Bearer ")) {
        throw new UnauthorizedResponse("Authorization header missing or malformed");
    }

    JwtUserDTO user;
    try {
        user = securityController.verifyToken(header.substring("Bearer ".length()));
        ctx.attribute("user", user);
    } catch (Exception e) {
        throw new UnauthorizedResponse("Invalid or expired token");
    }

    boolean ok = user.getRoles().stream()
            .map(String::toUpperCase)
            .anyMatch(allowed::contains);

    if (!ok) {
        throw new ForbiddenResponse("Forbidden. Required roles: " + allowed);
    }
}
```

**Important note on `ctx.matchedPath()`:** Javalin's context path is set to `/api` in `ApplicationConfig`. `ctx.matchedPath()` returns the path *after* the context path is stripped, so `GET /api/residents/` becomes `GET:/residents/` in the permission cache. All permission entries must use the stripped path format.

---

#### `SecurityController.java`
**Package:** `com.carebridge.controllers.security`

**Added:** `permissionService` field and `getMyPermissions()` handler.

```java
private final PermissionService permissionService = PermissionService.getInstance();

/**
 * GET /auth/me/permissions
 * Returns all { method, path } pairs the logged-in user's role is allowed to call,
 * including ANYONE endpoints.
 *
 * The endpoint is seeded as ANYONE in the DB (so AccessController lets it through),
 * but the handler verifies the JWT manually to extract the role.
 */
public Handler getMyPermissions() {
    return ctx -> {
        try {
            String header = ctx.header("Authorization");
            if (header == null || !header.startsWith("Bearer "))
                throw new UnauthorizedResponse("Authorization header missing");

            JwtUserDTO user = verifyToken(header.substring("Bearer ".length()));
            String role = user.getRoles().iterator().next();

            ctx.json(permissionService.getPermissionsForRole(role));
        } catch (UnauthorizedResponse e) {
            throw e;
        } catch (Exception e) {
            logger.error("getMyPermissions failed", e);
            ctx.status(500).json(...);
        }
    };
}
```

**Why is it seeded as ANYONE but still verifies the token manually?**  
The `AccessController` would pass the request through immediately if it sees `ANYONE`. Without the manual JWT check inside the handler, any unauthenticated caller could retrieve any role's permission list. The handler does its own `verifyToken()` call so the endpoint is effectively "must have a valid JWT" without needing a specific role entry in the DB.

---

#### `SecurityRoutes.java`
**Package:** `com.carebridge.routes`

**Added:** Route registration for `getMyPermissions`.

```java
// Added:
get("/me/permissions", security.getMyPermissions());
```

---

#### `HibernateConfig.java`
**Package:** `com.carebridge.config`

**Added:** Two new entity registrations in `getAnnotationConfiguration()`.

```java
// Added:
configuration.addAnnotatedClass(RoleEntity.class);
configuration.addAnnotatedClass(EndpointPermission.class);
```

**Fixed:** Dev DDL strategy changed from `create` to `update` in `setDevProperties()`.

```java
// BEFORE — wiped all tables (including custom roles/permissions) on every restart
// (base props set "create"; setDevProperties did not override it)

// AFTER — preserves existing data; only applies schema changes
private static Properties setDevProperties(Properties props) {
    props.put("hibernate.hbm2ddl.auto", "update");  // ← added
    // ...rest unchanged
}
```

| Environment | DDL mode | Effect |
|---|---|---|
| Dev (local) | `update` | Preserves data; updates schema |
| Deployed | `create` | Drops and recreates tables on startup |
| Test | `create-drop` | Creates before test, drops after |

The deployed `create` mode is intentional — the production database is fully managed through migration or re-seeding.

---

#### `Populator.java`
**Package:** `com.carebridge.config`

**Added:**
1. Call to `seedRolesAndPermissions()` inside `populate()`
2. Full `seedRolesAndPermissions()` method that seeds all default roles and every endpoint's allowed roles into the DB
3. `buildDefaultPermissions()` map with ~60 entries covering every route in the application

**Idempotency:** The Populator is safe to run on every startup. It uses `findOrCreate` for roles and catches 409 (duplicate) errors for permissions — existing entries are skipped, new ones are created.

```java
private static void seedRolesAndPermissions() {
    // Seed base roles
    for (String name : List.of("ANYONE", "USER", "ADMIN", "CAREWORKER", "GUARDIAN", "PLANNER")) {
        roleDAO.findOrCreate(name);
    }

    // Seed permissions — skip any that already exist (409)
    for (var entry : buildDefaultPermissions().entrySet()) {
        String[] parts = entry.getKey().split(":", 2);
        for (String roleName : entry.getValue()) {
            try {
                permDAO.create(parts[0], parts[1], roleDAO.findByName(roleName));
            } catch (ApiRuntimeException e) {
                if (e.getErrorCode() != 409) throw e;
            }
        }
    }
}
```

The `buildDefaultPermissions()` map defines the baseline permission set for the application. Example entries:

```java
Map.entry("GET:/residents/",          List.of("ADMIN", "CAREWORKER", "GUARDIAN")),
Map.entry("POST:/residents/create",   List.of("ADMIN")),
Map.entry("DELETE:/users/{id}",       List.of("ADMIN")),
Map.entry("GET:/auth/me/permissions", List.of("ANYONE")),
Map.entry("GET:/roles/",              List.of("ANYONE")),
Map.entry("POST:/roles/",             List.of("ADMIN")),
// ... ~60 entries total
```

---

### 6.2 Frontend

#### `App.jsx`
**Path:** `src/App.jsx`

**Before:** No permission checks. All nav links shown to every logged-in user.

**After:** Multiple changes:

1. **`PrivateRoute` component** — now calls `usePermissions()` internally so `can` is in scope:

```jsx
// BEFORE — no permission checking, any logged-in user could navigate anywhere
function PrivateRoute({ children }) {
  const { token } = readAuth();
  if (!token) return <Navigate to="/login" replace />;
  return children;
}

// AFTER — checks a specific permission when requiredPermission prop is passed
function PrivateRoute({ children, requiredPermission }) {
  const { token } = readAuth();
  const { can } = usePermissions();   // ← hook called inside component
  if (!token) return <Navigate to="/login" replace />;
  if (requiredPermission) {
    const { method, path } = requiredPermission;
    if (!can(method, path)) return null;  // renders nothing (not a redirect)
  }
  return children;
}
```

2. **Navbar guards** — every nav link is now conditional. The entire nav is hidden until `loaded` is true (prevents a flash of all links):

```jsx
// BEFORE — all links shown to everyone
{token && (
  <Nav>
    <Nav.Link to="/calendar">Calendar</Nav.Link>
    <Nav.Link to="/resident-overview">Resident Overview</Nav.Link>
    {/* ... */}
  </Nav>
)}

// AFTER — each link gated by can(), nav hidden until permissions loaded
{token && loaded && (
  <Nav>
    {can("GET",    "/events/")          && <Nav.Link to="/calendar">Calendar</Nav.Link>}
    {can("GET",    "/residents/")       && <Nav.Link to="/resident-overview">Resident Overview</Nav.Link>}
    {can("GET",    "/medication-charts/{chartId}") && <Nav.Link to="/medication">Medication</Nav.Link>}
    {can("POST",   "/residents/create") && <Nav.Link to="/create-resident">Opret Resident</Nav.Link>}
    {can("POST",   "/auth/register")    && <Nav.Link to="/admin/create-user">Opret Bruger</Nav.Link>}
    {can("DELETE", "/users/{id}")       && <Nav.Link to="/admin">Admin</Nav.Link>}
    {can("POST",   "/roles/")           && <Nav.Link to="/admin/roles">Rollestyring</Nav.Link>}
    {can("GET",    "/messages/")        && <Nav.Link to="/message-page">Beskeder</Nav.Link>}
  </Nav>
)}
```

3. **Route guards** — protected routes now pass a `requiredPermission`:

```jsx
<Route path="/admin" element={
  <PrivateRoute requiredPermission={{ method: "DELETE", path: "/users/{id}" }}>
    <Admin />
  </PrivateRoute>
} />

<Route path="/admin/roles" element={
  <PrivateRoute requiredPermission={{ method: "POST", path: "/roles/" }}>
    <RoleManagementPage />
  </PrivateRoute>
} />
```

4. **Logout** — clears the permission cache:

```jsx
const handleLogout = () => {
  clearPermissionCache();  // ← added
  logout();
  navigate("/login", { replace: true });
};
```

---

#### `api.js`
**Path:** `src/services/api.js`

**Before:** The 401 interceptor cleared the session on any `401` response, including when an authenticated user hit an endpoint they didn't have permission for (which was also returning `401` before the `AccessController` fix).

**After:** Only clears session on `401` (invalid/missing token). A `403` (authenticated but wrong role) does not log the user out.

```js
// BEFORE
api.interceptors.response.use(
  (res) => res,
  (err) => {
    if (err?.response?.status === 401) {
      localStorage.removeItem('token');
      localStorage.removeItem('user');
      // user_permissions was not cleared here either
    }
    return Promise.reject(err);
  }
);

// AFTER
api.interceptors.response.use(
  (res) => res,
  (err) => {
    const status = err?.response?.status;
    if (status === 401) {
      localStorage.removeItem('token');
      localStorage.removeItem('user');
      localStorage.removeItem('user_permissions');  // ← also clears permission cache
    }
    return Promise.reject(err);
  }
);
```

---

#### `auth.js`
**Path:** `src/services/auth.js`

**Added:** `user_permissions` is removed from `localStorage` on logout, so a user who logs out and a different user logs in does not inherit the previous user's permission cache.

```js
export function logout() {
  localStorage.removeItem("token");
  localStorage.removeItem("user");
  localStorage.removeItem("user_permissions");  // ← added
  notifyAuthChanged();
}
```

---

#### `roles.js`
**Path:** `src/services/roles.js`

**Before:** Did not exist or only contained generic role fetching.

**After:** Complete service layer for the role/permission management UI, plus the `getMyPermissions` function used by `usePermissions`:

```js
// Fetches the logged-in user's allowed endpoints (used by usePermissions hook)
export const getMyPermissions = () =>
  api.get("/auth/me/permissions").then((r) => r.data);

// Admin UI — role CRUD
export const getAllRoles    = () => api.get("/roles/").then((r) => r.data);
export const createRole    = (name) => api.post("/roles/", { name }).then((r) => r.data);
export const deleteRole    = (id) => api.delete(`/roles/${id}`);

// Admin UI — permission CRUD
export const getAllPermissions = () => api.get("/roles/permissions/").then((r) => r.data);
export const addPermission    = (method, path, roleName) =>
  api.post("/roles/permissions/", { method, path, roleName }).then((r) => r.data);
export const deletePermission = (id) => api.delete(`/roles/permissions/${id}`);
```

---

## 7. Database Changes

### New tables

#### `roles`

| Column | Type | Constraints |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `name` | `VARCHAR(50)` | NOT NULL, UNIQUE (`uq_roles_name`) |

Default seeded rows: `ANYONE`, `USER`, `ADMIN`, `CAREWORKER`, `GUARDIAN`, `PLANNER`

#### `endpoint_permissions`

| Column | Type | Constraints |
|---|---|---|
| `id` | `BIGSERIAL` | PK |
| `method` | `VARCHAR(10)` | NOT NULL |
| `path` | `VARCHAR(255)` | NOT NULL |
| `role_id` | `BIGINT` | NOT NULL, FK → `roles.id` |

Unique constraint: `uq_ep_method_path_role` on `(method, path, role_id)` — prevents duplicate grants.

The `path` column stores Javalin path templates (e.g. `/residents/{id}`) exactly as they appear in the route file. The `AccessController` uses `ctx.matchedPath()` which returns the same template format, so the lookup always matches.

### No changes to existing tables

All pre-existing tables (`users`, `residents`, `events`, etc.) are unchanged. The `users.role` column (a `VARCHAR` storing the role name as a plain string) continues to work as before — it just now references names that exist in the `roles` table rather than values from a Java enum.

---

## 8. API Changes

### New endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/auth/me/permissions` | Valid JWT (any role) | Returns `[{method, path}]` for the caller's role |
| `GET` | `/api/roles/` | ANYONE | Lists all roles |
| `POST` | `/api/roles/` | ADMIN | Creates a new role |
| `DELETE` | `/api/roles/{id}` | ADMIN | Deletes a role |
| `GET` | `/api/roles/permissions/` | ANYONE | Lists all endpoint permissions |
| `POST` | `/api/roles/permissions/` | ADMIN | Grants an endpoint to a role |
| `DELETE` | `/api/roles/permissions/{id}` | ADMIN | Revokes an endpoint permission |

### Changed HTTP status codes

| Scenario | Before | After |
|---|---|---|
| Valid JWT, role not allowed for endpoint | 401 | **403** |
| Missing/invalid JWT | 401 | 401 (unchanged) |
| No DB entry for endpoint | 401 | 401 (unchanged, fail-safe deny) |

The 401 → 403 change for role failures is critical. The frontend `api.js` interceptor only clears the session on 401. If authenticated users received 401 for "wrong role", they would be silently logged out whenever they hit a forbidden endpoint.

### `GET /api/auth/me/permissions` — Response format

```json
[
  { "method": "GET",    "path": "/events/" },
  { "method": "POST",   "path": "/events/" },
  { "method": "GET",    "path": "/residents/" },
  { "method": "GET",    "path": "/auth/me/permissions" }
]
```

The response includes endpoints granted to the user's specific role **plus** all ANYONE endpoints (public routes). The frontend stores these as `"METHOD:path"` strings in a `Set`.

---

## 9. Frontend Changes

### localStorage keys

| Key | Content | Cleared on |
|---|---|---|
| `token` | JWT string | Logout, 401 response |
| `user` | `{id, email, role, name}` JSON | Logout, 401 response |
| `user_permissions` | `{role, permissions: ["GET:/events/", ...]}` JSON | Logout, 401 response, role change |

### Permission caching strategy

The permission set is cached per-role. If a user's role changes (e.g. Admin reassigns them), the cache is invalidated on next page load because the stored role (`stored.role`) won't match the current JWT role.

```js
function loadFromStorage(role) {
  const stored = JSON.parse(localStorage.getItem("user_permissions"));
  if (stored.role !== role) return null;  // stale cache — ignore
  return new Set(stored.permissions);
}
```

**When does a user see updated permissions?**  
If an Admin adds or removes permissions for a role while a user with that role is logged in, the user will not see the change until they log out and log back in (or until the cache is cleared manually). This is an acceptable trade-off for the performance benefit of not fetching permissions on every page load.

### `can(method, path)` usage pattern

The `can` function takes an HTTP method and a Javalin-style path template. The path must match exactly what's stored in the database:

```jsx
can("GET",    "/events/")              // matches GET:/events/
can("DELETE", "/users/{id}")           // matches DELETE:/users/{id}
can("GET",    "/medication-charts/{chartId}")  // must match DB path exactly
```

### ADMIN superuser bypass

Admin users skip the API call entirely and get an `__admin__` sentinel in their permission set:

```js
if (role === "ADMIN") return new Set(["__admin__"]);

function can(method, path) {
  if (permSet.has("__admin__")) return true;  // bypasses all checks
  return permSet.has(`${method.toUpperCase()}:${path}`);
}
```

This means ADMIN always sees all nav links and can access all protected routes without any database lookup.

---

## 10. Authentication & Authorization Flow

### Login flow (unchanged)

1. `POST /api/auth/login` → returns `requiresTotpSetup`, `requires2FA`, or a full JWT
2. TOTP steps if needed (`/auth/2fa/setup`, `/auth/2fa/confirm`, `/auth/2fa/verify`)
3. Full JWT stored in `localStorage.token`
4. `user` object stored in `localStorage.user`

### Permission fetch (new — happens once per login)

5. `usePermissions` hook initialises
6. If ADMIN: skip API call, use `__admin__` sentinel
7. If other role and no cache: `GET /api/auth/me/permissions` (Bearer token required)
8. Response stored in `localStorage.user_permissions` as `{role, permissions: [...]}`
9. `loaded` becomes `true`, navbar renders

### Per-request authorization (backend)

Every non-OPTIONS request passes through `AccessController.accessHandler()`:

```
1. Look up "METHOD:path" in PermissionService cache
2. null → 401 (endpoint not configured)
3. ANYONE in allowed set → pass through
4. Verify JWT → 401 if missing/invalid
5. Check user's role against allowed set → 403 if no match
6. Set ctx.attribute("user", jwtUserDTO) and continue
```

### Logout flow (updated)

```js
clearPermissionCache()          // removes user_permissions from localStorage
logout()                        // removes token and user from localStorage
navigate("/login", { replace: true })
```

---

## 11. Bugs Fixed During This Refactoring

### Bug 1: Authenticated users logged out on page refresh

**Root cause:** The `api.js` 401 interceptor cleared `localStorage` on any `401`. The `AccessController` threw `UnauthorizedResponse` (401) when an authenticated user's role didn't match — even though the token was valid. On page refresh, the frontend re-fetched data, received a 401 for a forbidden endpoint, and cleared the token.

**Fix:** Two changes working together:
1. `AccessController` now throws `ForbiddenResponse` (403) for role mismatches
2. `api.js` interceptor only clears session on 401, ignores 403

### Bug 2: Custom permissions lost on backend restart

**Root cause:** `HibernateConfig.setBaseProperties()` set `hibernate.hbm2ddl.auto = "create"`. `setDevProperties()` did not override this. Every restart dropped and recreated all tables, wiping custom roles and permissions added through the UI.

**Fix:** `setDevProperties()` now explicitly sets `hbm2ddl.auto = "update"`, which preserves all table data across restarts and only applies additive schema changes.

### Bug 3: ADMIN couldn't see any nav links

**Root cause:** After adding `can()` guards to nav links, the ADMIN user had to wait for `GET /auth/me/permissions` to return before any links appeared. Since that endpoint returned all seeded permissions, it worked — but there was a visible flash.

**Fix:** ADMIN is special-cased: `usePermissions` immediately returns `__admin__` from `useState` initializer (synchronous, no API call). `loaded` is `true` from the first render.

### Bug 4: CAREWORKER could see Admin-only nav links

**Root cause:** The Admin nav link was gated on `can("GET", "/users/")` which `CAREWORKER` has. The Rollestyring link was ungated.

**Fix:** 
- Admin link gated on `can("DELETE", "/users/{id}")` — ADMIN-only permission
- Rollestyring gated on `can("POST", "/roles/")` — ADMIN-only permission

### Bug 5: `can` was undefined inside `PrivateRoute`

**Root cause:** `PrivateRoute` was a module-level function, not a component inside `App`. It couldn't access `can` from `App`'s `usePermissions()` call (different call site, different state).

**Fix:** `PrivateRoute` calls `usePermissions()` directly. Multiple hook instances are safe because they all read from the same `localStorage` cache.

---

## 12. Design Decisions & Trade-offs

### Why `ctx.matchedPath()` instead of `ctx.path()`?

`ctx.path()` returns the actual request path (e.g. `/residents/42`). `ctx.matchedPath()` returns the route template (e.g. `/residents/{id}`). The permission table stores templates, so `matchedPath()` is the correct lookup key. Using `path()` would require storing every individual resource URL in the DB.

### Why is `GET:/roles/` seeded as ANYONE?

The frontend's `RoleManagementPage` needs to fetch the list of roles to populate dropdowns. If it were ADMIN-only, the page would need special handling. Since role names are not sensitive data, ANYONE access is acceptable.

### Why not store permissions in the JWT?

JWTs are signed at login time. If an Admin changes a role's permissions, existing JWTs would still carry the old permission set until they expire. The current approach fetches permissions fresh from the DB (via `GET /auth/me/permissions`) at login, then caches them. This is a better tradeoff than embedding permissions in a 14-day JWT.

### Why use `localStorage` for the permission cache instead of fetching on every page load?

Performance and UX. Fetching on every navigation would add latency and cause a flash where nav links disappear then reappear. The trade-off is that a user must log out and back in to pick up permission changes made by an Admin while they were logged in. For a healthcare application with shift-based access patterns, this is acceptable.

### Why does `getMyPermissions` include ANYONE endpoints?

The frontend needs the full picture of what the user can call. If ANYONE endpoints were excluded, a SECURITY user who has been granted `GET /events/` would have that in their set, but `GET /auth/healthcheck` (ANYONE) would not appear in `can()` checks. Including ANYONE entries means the Set faithfully represents everything the user can reach.

### Fail-safe deny

If `PermissionService.getRolesFor()` returns `null` (no DB row for the endpoint), `AccessController` throws 401. This means **an endpoint with no permission entry is inaccessible to everyone**. New routes must be added to the Populator or granted through the UI before they can be called. This is intentional — it prevents accidentally-exposed endpoints.
