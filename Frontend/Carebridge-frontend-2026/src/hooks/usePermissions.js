import { useState, useEffect } from "react";
import { getMyPermissions } from "../services/roles";
import { getCurrentUser } from "../services/auth";

const STORAGE_KEY = "user_permissions";

function loadFromStorage(role) {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const stored = JSON.parse(raw);
    // Ugyldig hvis rollen er skiftet siden sidst
    if (stored.role !== role) return null;
    return new Set(stored.permissions);
  } catch {
    return null;
  }
}

function saveToStorage(role, permSet) {
  localStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({ role, permissions: [...permSet] })
  );
}

/** Ryd permissions ved logout */
export function clearPermissionCache() {
  localStorage.removeItem(STORAGE_KEY);
}

/**
 * Returnerer en `can(method, path)` funktion baseret på den loggede brugers rolle.
 *
 * - ADMIN er superuser og bypasser alle tjek.
 * - Alle andre roller henter deres tilladte endpoints fra GET /auth/me/permissions
 *   og gemmer resultatet i localStorage så næste sideindlæsning er øjeblikkelig.
 * - Permissions ryddes automatisk ved logout via clearPermissionCache().
 */
export function usePermissions() {
  const user = getCurrentUser();
  const role = user?.role?.toUpperCase() ?? null;

  const [permSet, setPermSet] = useState(() => {
    if (!role) return new Set();
    if (role === "ADMIN") return new Set(["__admin__"]);
    return loadFromStorage(role); // null = ikke cachet endnu
  });

  useEffect(() => {
    if (!role) {
      setPermSet(new Set());
      return;
    }

    if (role === "ADMIN") {
      setPermSet((prev) => (prev?.has("__admin__") ? prev : new Set(["__admin__"])));
      return;
    }

    const cached = loadFromStorage(role);
    if (cached !== null) {
      setPermSet(cached);
      return;
    }

    // Første login med denne rolle — hent fra backend og gem
    getMyPermissions()
      .then((perms) => {
        const set = new Set(perms.map((p) => `${p.method.toUpperCase()}:${p.path}`));
        saveToStorage(role, set);
        setPermSet(set);
      })
      .catch(() => setPermSet(new Set()));
  }, [role]);

  function can(method, path) {
    if (!permSet) return false;
    if (permSet.has("__admin__")) return true;
    return permSet.has(`${method.toUpperCase()}:${path}`);
  }

  return { can, loaded: permSet !== null };
}
