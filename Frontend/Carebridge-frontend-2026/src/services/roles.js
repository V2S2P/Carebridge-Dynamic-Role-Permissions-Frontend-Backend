import api from "./api";

export const getMyPermissions = () =>
  api.get("/auth/me/permissions").then((r) => r.data);

export const getAllRoles = () =>
  api.get("/roles/").then((r) => r.data);

export const createRole = (name) =>
  api.post("/roles/", { name }).then((r) => r.data);

export const deleteRole = (id) =>
  api.delete(`/roles/${id}`);

export const getAllPermissions = () =>
  api.get("/roles/permissions/").then((r) => r.data);

export const addPermission = (method, path, roleName) =>
  api.post("/roles/permissions/", { method, path, roleName }).then((r) => r.data);

export const deletePermission = (id) =>
  api.delete(`/roles/permissions/${id}`);
