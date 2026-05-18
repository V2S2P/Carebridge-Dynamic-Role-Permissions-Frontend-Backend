package com.carebridge.config;

import com.carebridge.dao.impl.EndpointPermissionDAO;
import com.carebridge.dao.impl.RoleEntityDAO;
import com.carebridge.entities.*;
import com.carebridge.entities.RoleEntity;
import com.carebridge.enums.EntryType;
import com.carebridge.enums.RiskAssessment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Populator {
    private static final Logger logger = LoggerFactory.getLogger(Populator.class);

    public static void populate(EntityManagerFactory emf) {
        seedUsers(emf);
        seedRolesAndPermissions();
    }

    // ===== USERS & TEST DATA =====

    private static void seedUsers(EntityManagerFactory emf) {
        EntityManager em = emf.createEntityManager();
        EntityTransaction tx = em.getTransaction();

        try {
            tx.begin();

            User admin = findUserByEmail(em, "admin@carebridge.io");
            if (admin == null) {
                admin = new User();
                admin.setName("Admin");
                admin.setEmail("admin@carebridge.io");
                admin.setPassword("admin123");
                admin.setRole("ADMIN");
                admin.setDisplayName("Admin User");
                admin.setDisplayEmail("admin@carebridge.io");
                admin.setDisplayPhone("000-0000-0000");
                admin.setInternalEmail("admin.internal@carebridge.io");
                admin.setInternalPhone("111-1111-1111");
                em.persist(admin);
            }

            User alice = findUserByEmail(em, "alice@carebridge.io");
            if (alice == null) {
                alice = new User();
                alice.setName("Alice");
                alice.setEmail("alice@carebridge.io");
                alice.setPassword("password123");
                alice.setRole("CAREWORKER");
                alice.setDisplayName("Alice");
                alice.setDisplayEmail("alice@carebridge.io");
                alice.setDisplayPhone("111-1111-1111");
                alice.setInternalEmail("alice.internal@carebridge.io");
                alice.setInternalPhone("222-2222-2222");
                em.persist(alice);
            }

            User guardian = findUserByEmail(em, "guardian@carebridge.io");
            if (guardian == null) {
                guardian = new User();
                guardian.setName("Guardian");
                guardian.setEmail("guardian@carebridge.io");
                guardian.setPassword("guardian123");
                guardian.setRole("GUARDIAN");
                guardian.setDisplayName("Guardian User");
                guardian.setDisplayEmail("guardian@carebridge.io");
                guardian.setDisplayPhone("444-4444-4444");
                em.persist(guardian);
            }

            Template defaultTemplate = findTemplateByTitle(em, "Default Test Template");
            if (defaultTemplate == null) {
                defaultTemplate = new Template();
                defaultTemplate.setTitle("Default Test Template");
                defaultTemplate.setUsable(true);
                em.persist(defaultTemplate);
            }

            Resident linkedResident = new Resident();
            linkedResident.setFirstName("Anna");
            linkedResident.setLastName("Andersen");
            linkedResident.setCprNr("010101-1234");

            Journal linkedJournal = new Journal();
            linkedJournal.setEntries(new ArrayList<>());
            linkedJournal.setResident(linkedResident);
            linkedResident.setJournal(linkedJournal);

            guardian.addResident(linkedResident);

            JournalEntry linkedEntry = new JournalEntry();
            linkedEntry.setAuthor(alice);
            linkedEntry.setJournal(linkedJournal);
            linkedEntry.setTitle("Linked resident note");
            linkedEntry.setEntryType(EntryType.NOTE);
            linkedEntry.setRiskAssessment(RiskAssessment.LOW);
            linkedEntry.setTemplate(defaultTemplate);
            linkedEntry.setCreatedAt(LocalDateTime.now());
            linkedEntry.setUpdatedAt(LocalDateTime.now());
            linkedEntry.setEditCloseTime(LocalDateTime.now().plusHours(24));
            linkedJournal.addEntry(linkedEntry);
            em.persist(linkedResident);

            Resident unlinkedResident = new Resident();
            unlinkedResident.setFirstName("Bent");
            unlinkedResident.setLastName("Berg");
            unlinkedResident.setCprNr("020202-5678");

            Journal unlinkedJournal = new Journal();
            unlinkedJournal.setEntries(new ArrayList<>());
            unlinkedJournal.setResident(unlinkedResident);
            unlinkedResident.setJournal(unlinkedJournal);

            JournalEntry unlinkedEntry = new JournalEntry();
            unlinkedEntry.setAuthor(alice);
            unlinkedEntry.setJournal(unlinkedJournal);
            unlinkedEntry.setTitle("Unlinked resident note");
            unlinkedEntry.setEntryType(EntryType.NOTE);
            unlinkedEntry.setRiskAssessment(RiskAssessment.LOW);
            unlinkedEntry.setTemplate(defaultTemplate);
            unlinkedEntry.setCreatedAt(LocalDateTime.now());
            unlinkedEntry.setUpdatedAt(LocalDateTime.now());
            unlinkedEntry.setEditCloseTime(LocalDateTime.now().plusHours(24));
            unlinkedJournal.addEntry(unlinkedEntry);
            em.persist(unlinkedResident);

            List<EventType> predefinedTypes = List.of(
                    new EventType("Meeting", "#007bff"),
                    new EventType("Task", "#28a745"),
                    new EventType("Reminder", "#ffc107"),
                    new EventType("Holiday", "#dc3545"),
                    new EventType("Private", "#6f42c1"),
                    new EventType("Other", "#adb5bd")
            );
            for (EventType type : predefinedTypes) {
                if (findEventTypeByName(em, type.getName()) == null) em.persist(type);
            }

            tx.commit();
            logger.info("Test data populated successfully.");
        } catch (RuntimeException ex) {
            if (tx.isActive()) tx.rollback();
            logger.error("Population failed", ex);
            throw ex;
        } finally {
            em.close();
        }
    }

    // ===== ROLES & PERMISSIONS =====

    private static void seedRolesAndPermissions() {
        RoleEntityDAO roleDAO = RoleEntityDAO.getInstance();
        EndpointPermissionDAO permDAO = EndpointPermissionDAO.getInstance();

        // Seed all roles
        for (String name : List.of("ANYONE", "USER", "ADMIN", "CAREWORKER", "GUARDIAN", "PLANNER")) {
            roleDAO.findOrCreate(name);
        }

        // Helper: add permission only if not already present
        // Map: "METHOD:path" -> role names
        Map<String, List<String>> perms = buildDefaultPermissions();

        for (var entry : perms.entrySet()) {
            String[] parts = entry.getKey().split(":", 2);
            String method = parts[0];
            String path   = parts[1];
            for (String roleName : entry.getValue()) {
                RoleEntity role = roleDAO.findByName(roleName);
                if (role == null) {
                    logger.warn("Role not found during permission seed: {}", roleName);
                    continue;
                }
                try {
                    permDAO.create(method, path, role);
                } catch (com.carebridge.exceptions.ApiRuntimeException e) {
                    if (e.getErrorCode() != 409) throw e; // 409 = already exists, skip
                }
            }
        }

        logger.info("Roles and permissions seeded.");
    }

    private static Map<String, List<String>> buildDefaultPermissions() {
        return Map.ofEntries(
            // Auth
            Map.entry("GET:/auth/healthcheck",        List.of("ANYONE")),
            Map.entry("GET:/auth/me/permissions",     List.of("ANYONE")),
            Map.entry("POST:/auth/login",              List.of("ANYONE")),
            Map.entry("POST:/auth/register",           List.of("ADMIN")),
            Map.entry("POST:/auth/user/addrole",       List.of("ADMIN")),
            Map.entry("PUT:/auth/{id}/role",           List.of("ADMIN")),
            Map.entry("PUT:/auth/role/{id}",           List.of("ADMIN")),
            Map.entry("GET:/auth/2fa/setup",           List.of("ANYONE")),
            Map.entry("POST:/auth/2fa/confirm",        List.of("ANYONE")),
            Map.entry("POST:/auth/2fa/verify",         List.of("ANYONE")),

            // Users
            Map.entry("GET:/users/careworkers",        List.of("PLANNER", "ADMIN")),
            Map.entry("GET:/users/",                   List.of("CAREWORKER", "ADMIN")),
            Map.entry("GET:/users/{id}",               List.of("CAREWORKER", "ADMIN")),
            Map.entry("POST:/users/",                  List.of("ADMIN")),
            Map.entry("PUT:/users/{id}",               List.of("ADMIN")),
            Map.entry("DELETE:/users/{id}",            List.of("ADMIN")),
            Map.entry("POST:/users/{id}/link-residents", List.of("ADMIN")),
            Map.entry("GET:/users/by-email/{email}",   List.of("ADMIN")),

            // Residents
            Map.entry("GET:/residents/",               List.of("ADMIN", "CAREWORKER", "GUARDIAN")),
            Map.entry("POST:/residents/create",        List.of("ADMIN")),
            Map.entry("PUT:/residents/{id}",           List.of("ADMIN")),
            Map.entry("DELETE:/residents/{id}",        List.of("ADMIN")),
            Map.entry("GET:/residents/{id}",           List.of("ADMIN")),
            Map.entry("PUT:/residents/deactivate/{id}", List.of("ADMIN")),
            Map.entry("GET:/residents/sorted",         List.of("ADMIN", "CAREWORKER", "GUARDIAN")),

            // Event types
            Map.entry("GET:/event-types/",             List.of("ANYONE")),
            Map.entry("GET:/event-types/{id}",         List.of("ANYONE")),
            Map.entry("POST:/event-types/",            List.of("ADMIN")),
            Map.entry("PUT:/event-types/{id}",         List.of("ADMIN")),
            Map.entry("DELETE:/event-types/{id}",      List.of("ADMIN")),

            // Events
            Map.entry("GET:/events/",                  List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("GET:/events/upcoming",          List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("GET:/events/creator/{userId}",  List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("GET:/events/{id}",              List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("POST:/events/",                 List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("PUT:/events/{id}",              List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("DELETE:/events/{id}",           List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("POST:/events/{id}/mark-seen",   List.of("CAREWORKER", "GUARDIAN", "ADMIN")),
            Map.entry("DELETE:/events/{id}/mark-seen", List.of("CAREWORKER", "GUARDIAN", "ADMIN")),

            // Journals
            Map.entry("GET:/journals/{journalId}/journal-entries",              List.of("ADMIN", "CAREWORKER", "GUARDIAN")),
            Map.entry("POST:/journals/{journalId}/journal-entries",             List.of("ADMIN", "CAREWORKER")),
            Map.entry("PUT:/journals/{journalId}/journal-entries/{entryId}",    List.of("ADMIN", "CAREWORKER")),
            Map.entry("GET:/journals/{journalId}/journal-entries/{entryId}",    List.of("ADMIN", "CAREWORKER", "GUARDIAN")),
            Map.entry("GET:/journals/{journalId}/journal-entries-data",         List.of("ADMIN", "CAREWORKER", "GUARDIAN")),

            // Templates
            Map.entry("GET:/templates/",               List.of("ANYONE")),
            Map.entry("POST:/templates/",              List.of("ADMIN")),
            Map.entry("GET:/templates/{id}",           List.of("ANYONE")),
            Map.entry("DELETE:/templates/{id}",        List.of("ADMIN")),

            // Dosages
            Map.entry("POST:/dosages/",                List.of("ADMIN")),
            Map.entry("PUT:/dosages/{id}",             List.of("ADMIN")),
            Map.entry("DELETE:/dosages/{id}",          List.of("ADMIN")),
            Map.entry("GET:/dosages/{residentId}/dosages", List.of("ADMIN", "CAREWORKER")),

            // Medication charts
            Map.entry("GET:/medication-charts/{chartId}",                               List.of("ADMIN", "CAREWORKER", "GUARDIAN")),
            Map.entry("POST:/medication-charts/{chartId}/medications",                  List.of("ADMIN", "CAREWORKER")),
            Map.entry("GET:/medication-charts/{chartId}/medications/{medicationId}",    List.of("ADMIN", "CAREWORKER", "GUARDIAN")),
            Map.entry("PUT:/medication-charts/{chartId}/medications/{medicationId}",    List.of("ADMIN", "CAREWORKER")),
            Map.entry("DELETE:/medication-charts/{chartId}/medications/{medicationId}", List.of("ADMIN")),

            // Audit logs
            Map.entry("GET:/audit-logs/",                              List.of("ADMIN")),
            Map.entry("GET:/audit-logs/medication/{medicationId}",     List.of("ADMIN", "CAREWORKER")),

            // Chat
            Map.entry("GET:/chatrooms/",               List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("GET:/chatrooms/{id}",           List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("POST:/chatrooms/",              List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("PUT:/chatrooms/{id}",           List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("DELETE:/chatrooms/{id}",        List.of("USER", "CAREWORKER", "ADMIN")),

            Map.entry("GET:/chatroom-users/",          List.of("USER", "ADMIN")),
            Map.entry("GET:/chatroom-users/{id}",      List.of("USER", "ADMIN")),
            Map.entry("POST:/chatroom-users/",         List.of("USER", "ADMIN")),
            Map.entry("PUT:/chatroom-users/{id}",      List.of("USER", "ADMIN")),
            Map.entry("DELETE:/chatroom-users/{id}",   List.of("USER", "ADMIN")),

            Map.entry("GET:/messages/",                List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("GET:/messages/{id}",            List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("POST:/messages/",               List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("PUT:/messages/{id}",            List.of("USER", "CAREWORKER", "ADMIN")),
            Map.entry("DELETE:/messages/{id}",         List.of("USER", "CAREWORKER", "ADMIN")),

            // Shifts
            Map.entry("POST:/shifts/",                 List.of("PLANNER", "ADMIN")),

            // Roles — læs-permissions er åbent for alle loggede brugere (bruges af frontend til nav-styring)
            Map.entry("GET:/roles/",                   List.of("ANYONE")),
            Map.entry("POST:/roles/",                  List.of("ADMIN")),
            Map.entry("DELETE:/roles/{id}",            List.of("ADMIN")),
            Map.entry("GET:/roles/permissions/",       List.of("ANYONE")),
            Map.entry("POST:/roles/permissions/",      List.of("ADMIN")),
            Map.entry("DELETE:/roles/permissions/{id}", List.of("ADMIN")),

            // Misc
            Map.entry("GET:/populate",                 List.of("ANYONE")),
            Map.entry("POST:/populate",                List.of("ANYONE"))
        );
    }

    // ===== HELPERS =====

    private static User findUserByEmail(EntityManager em, String email) {
        var list = em.createQuery("SELECT u FROM User u WHERE u.email = :email", User.class)
                .setParameter("email", email).getResultList();
        return list.isEmpty() ? null : list.get(0);
    }

    private static EventType findEventTypeByName(EntityManager em, String name) {
        var list = em.createQuery("SELECT et FROM EventType et WHERE et.name = :name", EventType.class)
                .setParameter("name", name).getResultList();
        return list.isEmpty() ? null : list.get(0);
    }

    private static Template findTemplateByTitle(EntityManager em, String title) {
        var list = em.createQuery("SELECT t FROM Template t WHERE t.title = :title", Template.class)
                .setParameter("title", title).getResultList();
        return list.isEmpty() ? null : list.get(0);
    }
}
