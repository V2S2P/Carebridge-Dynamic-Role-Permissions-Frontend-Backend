package com.carebridge.dao.impl;

import com.carebridge.config.HibernateConfig;
import com.carebridge.entities.RoleEntity;
import com.carebridge.exceptions.ApiRuntimeException;
import jakarta.persistence.EntityManagerFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class RoleEntityDAO {

    private static final Logger logger = LoggerFactory.getLogger(RoleEntityDAO.class);
    private static RoleEntityDAO instance;
    private final EntityManagerFactory emf;

    private RoleEntityDAO() {
        this.emf = HibernateConfig.getEntityManagerFactory();
    }

    public static synchronized RoleEntityDAO getInstance() {
        if (instance == null) instance = new RoleEntityDAO();
        return instance;
    }

    public List<RoleEntity> readAll() {
        try (var em = emf.createEntityManager()) {
            return em.createQuery("SELECT r FROM RoleEntity r ORDER BY r.name", RoleEntity.class).getResultList();
        } catch (Exception e) {
            logger.error("Error reading all roles", e);
            throw new ApiRuntimeException(500, "Error reading roles: " + e.getMessage());
        }
    }

    public RoleEntity findByName(String name) {
        try (var em = emf.createEntityManager()) {
            var list = em.createQuery("SELECT r FROM RoleEntity r WHERE UPPER(r.name) = UPPER(:name)", RoleEntity.class)
                    .setParameter("name", name)
                    .getResultList();
            return list.isEmpty() ? null : list.get(0);
        } catch (Exception e) {
            logger.error("Error finding role by name {}", name, e);
            throw new ApiRuntimeException(500, "Error finding role: " + e.getMessage());
        }
    }

    public RoleEntity findById(Long id) {
        try (var em = emf.createEntityManager()) {
            return em.find(RoleEntity.class, id);
        } catch (Exception e) {
            logger.error("Error finding role by id {}", id, e);
            throw new ApiRuntimeException(500, "Error finding role: " + e.getMessage());
        }
    }

    public RoleEntity create(String name) {
        if (name == null || name.isBlank()) throw new ApiRuntimeException(400, "Role name cannot be blank");
        String upper = name.toUpperCase();
        if (findByName(upper) != null) throw new ApiRuntimeException(409, "Role already exists: " + upper);

        try (var em = emf.createEntityManager()) {
            em.getTransaction().begin();
            RoleEntity role = new RoleEntity(upper);
            em.persist(role);
            em.getTransaction().commit();
            logger.info("Role created: {}", upper);
            return role;
        } catch (ApiRuntimeException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error creating role {}", name, e);
            throw new ApiRuntimeException(500, "Error creating role: " + e.getMessage());
        }
    }

    public void delete(Long id) {
        try (var em = emf.createEntityManager()) {
            em.getTransaction().begin();
            RoleEntity role = em.find(RoleEntity.class, id);
            if (role == null) throw new ApiRuntimeException(404, "Role not found: id=" + id);
            em.remove(role);
            em.getTransaction().commit();
            logger.info("Role deleted: id={}", id);
        } catch (ApiRuntimeException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error deleting role {}", id, e);
            throw new ApiRuntimeException(500, "Error deleting role: " + e.getMessage());
        }
    }

    // Used by Populator — creates only if not already present
    public RoleEntity findOrCreate(String name) {
        RoleEntity existing = findByName(name);
        if (existing != null) return existing;
        return create(name);
    }
}
