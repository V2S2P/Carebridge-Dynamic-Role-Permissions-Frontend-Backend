# Dynamisk Rolle-System — Refaktorering

## Oversigt

Denne refaktorering erstatter det hardcodede Java-enum-baserede rollesystem med et fuldt dynamisk, databasedrevet system. Roller og endpoint-tilladelser kan nu oprettes, ændres og slettes fra frontend uden at røre backend-koden.

---

## Problemet med det gamle system

```java
// Før: roller var låst fast i koden
public enum Role implements RouteRole {
    ANYONE, USER, ADMIN, CAREWORKER, GUARDIAN, PLANNER
}

// Alle routes hardcodede hvilke roller der måtte kalde dem
get("/", controller::readAll, Role.ADMIN, Role.CAREWORKER, Role.GUARDIAN);
```

Konsekvensen: enhver ændring i rollestrukturen krævede kodeændring + redeploy.

---

## Det nye system

Roller og endpoint-tilladelser lever i databasen. `AccessController` slår op i en in-memory cache ved hvert request. Ændringer fra frontend invaliderer cachen, og næste request loader de nye tilladelser.

```
Frontend → POST /api/roles/permissions → DB → cache invalideret → ny adgang aktiv
```

---

## Nye filer

### `entities/DynamicRole.java`
Erstatter enum'et som Javalins `RouteRole`-type. Wrapper der holder et rollenavn som `String`.

```java
public class DynamicRole implements RouteRole {
    private final String name; // f.eks. "ADMIN"
}
```

Bruges ikke længere i route-filer (routes har ingen rolle-argumenter), men bruges internt hvis Javalins `RouteRole`-interface skal implementeres.

---

### `entities/RoleEntity.java`
JPA-entitet for tabellen `roles`. Oprettes i databasen ved opstart.

```
roles
├── id   (PK, auto-increment)
└── name (UNIQUE, f.eks. "ADMIN", "NURSE")
```

---

### `entities/EndpointPermission.java`
JPA-entitet for tabellen `endpoint_permissions`. Kobler en HTTP-metode + sti til en rolle.

```
endpoint_permissions
├── id      (PK, auto-increment)
├── method  (f.eks. "GET", "POST")
├── path    (f.eks. "/residents/", "/residents/{id}")
└── role_id (FK → roles.id)
```

Unik constraint på `(method, path, role_id)` forhindrer dubletter.

---

### `dao/impl/RoleEntityDAO.java`
Singleton DAO med metoderne:
- `readAll()` — hent alle roller
- `findByName(name)` — opslag på rollenavn
- `findById(id)` — opslag på ID
- `create(name)` — opret ny rolle (kaster 409 ved duplikat)
- `delete(id)` — slet rolle
- `findOrCreate(name)` — bruges af Populator til at sikre en rolle eksisterer

---

### `dao/impl/EndpointPermissionDAO.java`
Singleton DAO med metoderne:
- `readAll()` — hent alle permissions (med eager-loaded rolle)
- `findById(id)` — opslag på ID
- `create(method, path, role)` — opret ny permission (kaster 409 ved duplikat)
- `delete(id)` — slet permission

---

### `services/PermissionService.java`
Singleton service med in-memory cache. Ker-stykket i det dynamiske system.

```java
// Cache-format: "GET:/residents/" → {"ADMIN", "CAREWORKER", "GUARDIAN"}
private volatile Map<String, Set<String>> cache;
```

**Metoder:**
- `getRolesFor(method, path)` — returnerer `Set<String>` med tilladte roller, eller `null` hvis ingen DB-entry (→ adgang nægtes)
- `invalidate()` — markerer cachen som forældet; næste request loader fra DB
- `ensureLoaded()` / `reload()` — lazy-loader fra DB ved første brug

**Vigtig adfærd:**
- `null` retur = ingen DB-entry = adgang nægtes (fail-safe)
- `{"ANYONE"}` = offentlig rute, ingen JWT-tjek
- Cachen holdes i hukommelsen og genindlæses kun ved `invalidate()`-kald

---

### `controllers/impl/RoleController.java`
REST-controller med endpoints til at styre roller og permissions fra frontend.

**Rolleendpoints:**
| Metode | Sti | Beskrivelse |
|---|---|---|
| `GET` | `/api/roles/` | Hent alle roller |
| `POST` | `/api/roles/` | Opret ny rolle |
| `DELETE` | `/api/roles/{id}` | Slet en rolle |

**Permission-endpoints:**
| Metode | Sti | Beskrivelse |
|---|---|---|
| `GET` | `/api/roles/permissions/` | Hent alle endpoint-permissions |
| `POST` | `/api/roles/permissions/` | Tilknyt en rolle til et endpoint |
| `DELETE` | `/api/roles/permissions/{id}` | Fjern en tilknytning |

Efter hver `POST` og `DELETE` på permissions kaldes `PermissionService.invalidate()` så cachen genindlæses.

---

### `routes/RoleRoute.java`
Route-definition for `/api/roles/**`. Registreres i `Routes.java`.

---

### `dtos/AddPermissionRequestDTO.java`
Request-body til `POST /api/roles/permissions/`:

```json
{
  "method": "GET",
  "path": "/residents/",
  "roleName": "NURSE"
}
```

---

## Ændrede filer

### `entities/User.java`
`Role`-enum erstattet af `String` for `role`-feltet.

```java
// Før
@Enumerated(EnumType.STRING)
@Column(nullable = false, length = 16)
private Role role = Role.USER;

// Efter
@Column(nullable = false, length = 50)
private String role = "USER";
```

Konstruktøren, `addRole()`, `removeRole()`, `getRole()` og `setRole()` er opdateret tilsvarende. `ISecurityUser`-interfacet er også opdateret: `addRole(Role)` → `addRole(String)`.

---

### `dtos/UserDTO.java`
`Role role` → `String role`.

---

### `dtos/ChangeRoleRequestDTO.java`
`Role role` → `String role`. Frontend sender nu rollen som en fri streng, f.eks. `{ "role": "NURSE" }`.

---

### `dtos/RegisterUserDTO.java`
`Role role` → `String role`. Samme princip: fri streng fra frontend.

---

### `services/mappers/UserMapper.java`
`u.getRole().name()` → `u.getRole()` (da `getRole()` allerede returnerer en `String`).

---

### `services/ResidentService.java`
```java
// Før
if (currentUser.getRole() == Role.GUARDIAN)

// Efter
if ("GUARDIAN".equalsIgnoreCase(currentUser.getRole()))
```

---

### `controllers/security/AccessController.java`
Fuldstændig omskrevet. Ignorerer nu `ctx.routeRoles()` og bruger `PermissionService` i stedet.

```java
// Gammel logik
Set<RouteRole> allowed = ctx.routeRoles();
if (allowed.isEmpty() || allowed.contains(Role.ANYONE)) return;

// Ny logik
Set<String> allowed = permissionService.getRolesFor(method, path);
if (allowed == null)           → 401 (ingen DB-entry = adgang nægtes)
if (allowed.contains("ANYONE") → tillad (offentlig rute)
// → verificer JWT, tjek roller
```

---

### `controllers/security/SecurityController.java`
- `changeRole()` tager nu `String` i stedet for `Role` enum
- `buildJwtUser()`: `user.getRole().name()` → `user.getRole()`
- `login()`, `totpConfirm()`, `totpVerify()`, `register()`: alle `.getRole().name()` → `.getRole()`
- Import af `Role` enum fjernet

---

### `dao/security/ISecurityDAO.java`
Metodesignaturer opdateret:
```java
// Før
User createUser(..., Role role);
User changeRole(Long userId, Role newRole);

// Efter
User createUser(..., String role);
User changeRole(Long userId, String newRole);
```

---

### `dao/security/SecurityDAO.java`
Implementering opdateret i tråd med interfaceændringerne. `Role` enum-import fjernet.

---

### `dao/impl/UserDAO.java`
- Import af `Role` enum fjernet
- `u.getRole() == null` → `u.getRole() == null || u.getRole().isBlank()`
- `guardian.getRole() != Role.GUARDIAN` → `!"GUARDIAN".equalsIgnoreCase(guardian.getRole())`

---

### `controllers/impl/UserController.java`
- Import af `Role` enum fjernet
- `u.getRole() == Role.CAREWORKER` → `"CAREWORKER".equalsIgnoreCase(u.getRole())`
- `guardian.getRole() != Role.GUARDIAN` → `!"GUARDIAN".equalsIgnoreCase(guardian.getRole())`

---

### `config/HibernateConfig.java`
- `Role.class` og `ChatRoomDTO`-import fjernet
- `RoleEntity.class` og `EndpointPermission.class` registreret

```java
// Før
configuration.addAnnotatedClass(Role.class);

// Efter
configuration.addAnnotatedClass(RoleEntity.class);
configuration.addAnnotatedClass(EndpointPermission.class);
```

---

### `config/Populator.java`
Opdelt i to metoder:

1. **`seedUsers()`** — opretter test-brugere, residents og event-typer som før, men med `String`-roller (`"ADMIN"`, `"CAREWORKER"` osv.)
2. **`seedRolesAndPermissions()`** — ny metode der:
   - Opretter alle standard-roller i DB (`ANYONE`, `USER`, `ADMIN`, `CAREWORKER`, `GUARDIAN`, `PLANNER`)
   - Seeder alle eksisterende endpoint-permissions i DB (spejl af de gamle hardcodede route-roller)
   - Bruger `findOrCreate` og ignorerer 409-fejl så genstart er idempotent

---

### Alle route-filer
Alle 14 route-filer er opdateret til at kalde Javalin uden rolle-argumenter:

```java
// Før
get("/", controller::readAll, Role.ADMIN, Role.CAREWORKER, Role.GUARDIAN);

// Efter
get("/", controller::readAll);
```

Berørte filer: `ResidentRoute`, `UserRoute`, `EventRoute`, `EventTypeRoute`, `JournalEntryRoutes`, `TemplateRoute`, `DosageRoute`, `MedicationRoute`, `AuditLogRoute`, `ChatRoomRoutes`, `ChatRoomUserRoute`, `MessageRoute`, `ShiftRoute`, `SecurityRoutes`, `Routes`.

---

### `App.java`
`Role.ADMIN` / `Role.USER` erstattet med strings i konstruktørkald.

---

## Slettet fil

| Fil | Årsag |
|---|---|
| `entities/enums/Role.java` | Erstattet af `RoleEntity` (DB) og `DynamicRole` (Javalin wrapper) |

---

## Flows

### Request-flow (beskyttet endpoint)

```
1. Klient sender: GET /api/residents/ + Bearer token
2. AccessController.accessHandler():
   a. Slår op: PermissionService.getRolesFor("GET", "/residents/")
   b. Cache returnerer: {"ADMIN", "CAREWORKER", "GUARDIAN"}
   c. Verificerer JWT-token → udtrækker rolle fra token
   d. Tjekker om brugerens rolle er i allowed-sættet
   e. OK → request fortsætter til controller
```

### Request-flow (offentligt endpoint)

```
1. Klient sender: GET /api/auth/healthcheck (ingen token)
2. AccessController:
   a. Slår op: PermissionService.getRolesFor("GET", "/auth/healthcheck")
   b. Cache returnerer: {"ANYONE"}
   c. Returnerer straks — ingen JWT-tjek
```

### Tilføj ny rolle fra frontend

```
1. POST /api/roles/        { "name": "NURSE" }
   → RoleEntity("NURSE") oprettes i DB

2. POST /api/roles/permissions/
   { "method": "GET", "path": "/residents/", "roleName": "NURSE" }
   → EndpointPermission oprettes i DB
   → PermissionService.invalidate() kaldes

3. Næste request mod GET /residents/:
   → Cache er tom → reload() fra DB
   → allowed = {"ADMIN", "CAREWORKER", "GUARDIAN", "NURSE"}
   → En bruger med rolle "NURSE" i JWT får nu adgang
```

---

## Kendte begrænsninger

### Testfiler er ikke opdateret
Testfilerne i `src/test/java/` importerer stadig den gamle `Role` enum og skal opdateres manuelt. Berørte filer:
- `dao/UserDAOTest.java`
- `dao/EventDAOTest.java`
- `dao/MessageDAOTest.java`
- `dao/ResidentDAOTest.java`
- `com/carebridge/config/TestPopulator.java`

### Paths skal matche præcist
`PermissionService` bruger `ctx.matchedPath()` som nøgle (f.eks. `/residents/{id}`). Paths i `Populator.buildDefaultPermissions()` skal matche nøjagtigt hvad Javalin returnerer. Brug `/api/routes`-endpointet til at inspicere de registrerede stier ved opstart.

### Ingen cache-persistering
Cachen holdes kun i hukommelsen. Ved genstart genindlæses den automatisk fra databasen — men DB skal være populeret (Populator kører ved opstart).

### `hbm2ddl.auto = create`
Tabellerne `roles` og `endpoint_permissions` droppes og genskabes ved hver opstart. Ændringer lavet via frontend mistes derved. Ændr til `update` eller `validate` i et produktionsmiljø.
