package com.carebridge.dao.impl;

import com.carebridge.config.HibernateConfig;
import com.carebridge.entities.EndpointPermission;
import com.carebridge.entities.RoleEntity;
import com.carebridge.exceptions.ApiRuntimeException;
import jakarta.persistence.EntityManagerFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class EndpointPermissionDAO {

    private static final Logger logger = LoggerFactory.getLogger(EndpointPermissionDAO.class);
    private static EndpointPermissionDAO instance;
    private final EntityManagerFactory emf;

    private EndpointPermissionDAO() {
        this.emf = HibernateConfig.getEntityManagerFactory();
    }

    public static synchronized EndpointPermissionDAO getInstance() {
        if (instance == null) instance = new EndpointPermissionDAO();
        return instance;
    }

    public List<EndpointPermission> readAll() {
        try (var em = emf.createEntityManager()) {
            return em.createQuery(
                "SELECT ep FROM EndpointPermission ep JOIN FETCH ep.role ORDER BY ep.path, ep.method",
                EndpointPermission.class
            ).getResultList();
        } catch (Exception e) {
            logger.error("Error reading all endpoint permissions", e);
            throw new ApiRuntimeException(500, "Error reading permissions: " + e.getMessage());
        }
    }

    public EndpointPermission findById(Long id) {
        try (var em = emf.createEntityManager()) {
            return em.find(EndpointPermission.class, id);
        } catch (Exception e) {
            throw new ApiRuntimeException(500, "Error finding permission: " + e.getMessage());
        }
    }

    public EndpointPermission create(String method, String path, RoleEntity role) {
        if (method == null || path == null || role == null)
            throw new ApiRuntimeException(400, "Method, path and role are required");

        try (var em = emf.createEntityManager()) {
            // Check for duplicate
            var existing = em.createQuery(
                "SELECT ep FROM EndpointPermission ep WHERE UPPER(ep.method) = UPPER(:method) AND ep.path = :path AND ep.role.id = :roleId",
                EndpointPermission.class
            ).setParameter("method", method)
             .setParameter("path", path)
             .setParameter("roleId", role.getId())
             .getResultList();

            if (!existing.isEmpty()) throw new ApiRuntimeException(409, "Permission already exists");

            em.getTransaction().begin();
            RoleEntity managedRole = em.find(RoleEntity.class, role.getId());
            if (managedRole == null) throw new ApiRuntimeException(404, "Role not found");
            EndpointPermission ep = new EndpointPermission(method, path, managedRole);
            em.persist(ep);
            em.getTransaction().commit();
            logger.info("Permission added: {} {} -> {}", method, path, role.getName());
            return ep;
        } catch (ApiRuntimeException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error creating permission", e);
            throw new ApiRuntimeException(500, "Error creating permission: " + e.getMessage());
        }
    }

    public void delete(Long id) {
        try (var em = emf.createEntityManager()) {
            em.getTransaction().begin();
            EndpointPermission ep = em.find(EndpointPermission.class, id);
            if (ep == null) throw new ApiRuntimeException(404, "Permission not found: id=" + id);
            em.remove(ep);
            em.getTransaction().commit();
            logger.info("Permission deleted: id={}", id);
        } catch (ApiRuntimeException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error deleting permission {}", id, e);
            throw new ApiRuntimeException(500, "Error deleting permission: " + e.getMessage());
        }
    }
}
