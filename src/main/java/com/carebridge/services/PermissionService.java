package com.carebridge.services;

import com.carebridge.dao.impl.EndpointPermissionDAO;
import com.carebridge.entities.EndpointPermission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * In-memory cache of endpoint → allowed roles, loaded from the database.
 * Call invalidate() after any permission change so the next request reloads.
 */
public class PermissionService {

    private static final Logger logger = LoggerFactory.getLogger(PermissionService.class);
    private static PermissionService instance;

    // "GET:/residents/" -> {"ADMIN", "CAREWORKER"}
    private volatile Map<String, Set<String>> cache = new HashMap<>();
    private volatile boolean loaded = false;

    private final EndpointPermissionDAO permissionDAO = EndpointPermissionDAO.getInstance();

    private PermissionService() {}

    public static synchronized PermissionService getInstance() {
        if (instance == null) instance = new PermissionService();
        return instance;
    }

    /**
     * Returns allowed roles for the given method+path, or null if no entry exists.
     * null = no DB entry = deny (fail-safe).
     */
    public Set<String> getRolesFor(String method, String path) {
        ensureLoaded();
        return cache.get(method.toUpperCase() + ":" + path);
    }

    /**
     * Returns all {method, path} pairs accessible to the given role,
     * including endpoints open to ANYONE.
     */
    public List<Map<String, String>> getPermissionsForRole(String role) {
        ensureLoaded();
        String upperRole = role.toUpperCase();
        List<Map<String, String>> result = new java.util.ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : cache.entrySet()) {
            if (entry.getValue().contains(upperRole) || entry.getValue().contains("ANYONE")) {
                String[] parts = entry.getKey().split(":", 2);
                result.add(Map.of("method", parts[0], "path", parts[1]));
            }
        }
        return result;
    }

    public synchronized void invalidate() {
        loaded = false;
        logger.info("Permission cache invalidated");
    }

    private synchronized void ensureLoaded() {
        if (!loaded) reload();
    }

    private void reload() {
        try {
            List<EndpointPermission> all = permissionDAO.readAll();
            Map<String, Set<String>> newCache = new HashMap<>();
            for (EndpointPermission ep : all) {
                String key = ep.getMethod().toUpperCase() + ":" + ep.getPath();
                newCache.computeIfAbsent(key, k -> new HashSet<>())
                        .add(ep.getRole().getName().toUpperCase());
            }
            this.cache = newCache;
            this.loaded = true;
            logger.info("Permission cache loaded: {} entries", all.size());
        } catch (Exception e) {
            logger.error("Failed to load permissions from DB", e);
            // Keep old cache on failure rather than wiping it
        }
    }
}
