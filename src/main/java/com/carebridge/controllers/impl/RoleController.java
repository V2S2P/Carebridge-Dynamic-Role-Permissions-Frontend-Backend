package com.carebridge.controllers.impl;

import com.carebridge.dao.impl.EndpointPermissionDAO;
import com.carebridge.dao.impl.RoleEntityDAO;
import com.carebridge.dtos.AddPermissionRequestDTO;
import com.carebridge.entities.EndpointPermission;
import com.carebridge.entities.RoleEntity;
import com.carebridge.exceptions.ApiRuntimeException;
import com.carebridge.services.PermissionService;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.http.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

public class RoleController {

    private static final Logger logger = LoggerFactory.getLogger(RoleController.class);
    private final RoleEntityDAO roleDAO = RoleEntityDAO.getInstance();
    private final EndpointPermissionDAO permissionDAO = EndpointPermissionDAO.getInstance();
    private final PermissionService permissionService = PermissionService.getInstance();
    private final ObjectMapper mapper = new ObjectMapper();

    // ===== ROLES =====

    public void getAllRoles(Context ctx) {
        try {
            List<RoleEntity> roles = roleDAO.readAll();
            ctx.json(roles.stream()
                    .map(r -> Map.of("id", r.getId(), "name", r.getName()))
                    .toList());
        } catch (Exception e) {
            logger.error("getAllRoles failed", e);
            ctx.status(500).json(Map.of("msg", "Internal error"));
        }
    }

    public void createRole(Context ctx) {
        ObjectNode out = mapper.createObjectNode();
        try {
            String name = ctx.bodyAsClass(Map.class).get("name").toString();
            RoleEntity created = roleDAO.create(name);
            ctx.status(201).json(Map.of("id", created.getId(), "name", created.getName()));
        } catch (ApiRuntimeException e) {
            ctx.status(e.getErrorCode()).json(out.put("msg", e.getMessage()));
        } catch (Exception e) {
            logger.error("createRole failed", e);
            ctx.status(500).json(out.put("msg", "Internal error"));
        }
    }

    public void deleteRole(Context ctx) {
        ObjectNode out = mapper.createObjectNode();
        try {
            Long id = Long.parseLong(ctx.pathParam("id"));
            roleDAO.delete(id);
            ctx.status(204);
        } catch (ApiRuntimeException e) {
            ctx.status(e.getErrorCode()).json(out.put("msg", e.getMessage()));
        } catch (NumberFormatException e) {
            ctx.status(400).json(out.put("msg", "Invalid id"));
        } catch (Exception e) {
            logger.error("deleteRole failed", e);
            ctx.status(500).json(out.put("msg", "Internal error"));
        }
    }

    // ===== PERMISSIONS =====

    public void getAllPermissions(Context ctx) {
        try {
            List<EndpointPermission> all = permissionDAO.readAll();
            ctx.json(all.stream()
                    .map(ep -> Map.of(
                            "id", ep.getId(),
                            "method", ep.getMethod(),
                            "path", ep.getPath(),
                            "role", ep.getRole().getName()
                    ))
                    .toList());
        } catch (Exception e) {
            logger.error("getAllPermissions failed", e);
            ctx.status(500).json(Map.of("msg", "Internal error"));
        }
    }

    public void addPermission(Context ctx) {
        ObjectNode out = mapper.createObjectNode();
        try {
            AddPermissionRequestDTO req = ctx.bodyAsClass(AddPermissionRequestDTO.class);
            if (req.getMethod() == null || req.getPath() == null || req.getRoleName() == null)
                throw new ApiRuntimeException(400, "method, path and roleName are required");

            RoleEntity role = roleDAO.findByName(req.getRoleName());
            if (role == null) throw new ApiRuntimeException(404, "Role not found: " + req.getRoleName());

            EndpointPermission ep = permissionDAO.create(req.getMethod(), req.getPath(), role);
            permissionService.invalidate();

            ctx.status(201).json(Map.of(
                    "id", ep.getId(),
                    "method", ep.getMethod(),
                    "path", ep.getPath(),
                    "role", ep.getRole().getName()
            ));
        } catch (ApiRuntimeException e) {
            ctx.status(e.getErrorCode()).json(out.put("msg", e.getMessage()));
        } catch (Exception e) {
            logger.error("addPermission failed", e);
            ctx.status(500).json(out.put("msg", "Internal error"));
        }
    }

    public void deletePermission(Context ctx) {
        ObjectNode out = mapper.createObjectNode();
        try {
            Long id = Long.parseLong(ctx.pathParam("id"));
            permissionDAO.delete(id);
            permissionService.invalidate();
            ctx.status(204);
        } catch (ApiRuntimeException e) {
            ctx.status(e.getErrorCode()).json(out.put("msg", e.getMessage()));
        } catch (NumberFormatException e) {
            ctx.status(400).json(out.put("msg", "Invalid id"));
        } catch (Exception e) {
            logger.error("deletePermission failed", e);
            ctx.status(500).json(out.put("msg", "Internal error"));
        }
    }
}
