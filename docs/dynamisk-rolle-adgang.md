# Dynamisk rolleadgang på endpoints

## Kort svar: Ja, men med en vigtig begrænsning

**Begrænsningen:** `Role` er et Java-enum — nye *rolletyper* kan ikke oprettes dynamisk. Du kan kun omfordele hvilke *eksisterende* roller (`ADMIN`, `CAREWORKER`, osv.) der har adgang til hvilke endpoints.

---

## Hvordan det ville virke

Javalin bager rollerne ind i routedefinitionen ved opstart (`ctx.routeRoles()` returnerer hvad der stod i koden). Du kan **ikke** ændre det ved runtime.

Men du kan gøre `AccessController` til at **ignorere `ctx.routeRoles()`** og i stedet slå op i en database-tabel:

### 1. DB-tabel

```sql
CREATE TABLE endpoint_permissions (
    method  VARCHAR(10),   -- "GET", "POST" osv.
    path    VARCHAR(255),  -- "/residents", "/residents/{id}" osv.
    role    VARCHAR(32),   -- "ADMIN", "CAREWORKER" osv.
    PRIMARY KEY (method, path, role)
);
```

### 2. AccessController bruger DB i stedet for `ctx.routeRoles()`

```java
public void accessHandler(Context ctx) {
    if ("OPTIONS".equalsIgnoreCase(ctx.method().toString())) return;

    // Slå op i DB i stedet for ctx.routeRoles()
    Set<String> allowedRoles = permissionDAO.getRolesFor(ctx.method().toString(), ctx.path());

    if (allowedRoles.isEmpty() || allowedRoles.contains("ANYONE")) return;

    // Resten er som nu: verificer JWT, tjek roller
    JwtUserDTO user = verifyFromHeader(ctx);
    boolean ok = user.getRoles().stream().anyMatch(allowedRoles::contains);
    if (!ok) throw new UnauthorizedResponse("Forbidden");
}
```

### 3. Admin-endpoint til at styre det fra frontend

```
GET  /api/permissions    → hent alle endpoint-tilladelser
PUT  /api/permissions    → opdatér roller for et endpoint
```

Kun `Role.ADMIN` må kalde disse.

---

## Den store afvejning

| | Fordel | Ulempe |
|---|---|---|
| **Dynamisk DB-opslag** | Ændr adgang fra frontend uden redeploy | DB-kald på *hvert eneste* request (løses med cache) |
| **Hardcodet (nu)** | Simpelt, synligt i kode, ingen runtime-fejl | Kræver redeploy ved ændringer |
