import { useEffect, useState } from "react";
import {
  Card,
  Table,
  Button,
  Form,
  Badge,
  Row,
  Col,
  Alert,
  Spinner,
} from "react-bootstrap";
import {
  getAllRoles,
  createRole,
  deleteRole,
  getAllPermissions,
  addPermission,
  deletePermission,
} from "../services/roles";

const HTTP_METHODS = ["GET", "POST", "PUT", "DELETE"];

const METHOD_COLORS = {
  GET: "success",
  POST: "primary",
  PUT: "warning",
  DELETE: "danger",
};

export default function RoleManagementPage() {
  const [roles, setRoles] = useState([]);
  const [permissions, setPermissions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [success, setSuccess] = useState(null);

  // New role form
  const [newRoleName, setNewRoleName] = useState("");

  // New permission form
  const [permMethod, setPermMethod] = useState("GET");
  const [permPath, setPermPath] = useState("");
  const [permRole, setPermRole] = useState("");

  // ===== LOAD =====

  useEffect(() => {
    loadAll();
  }, []);

  async function loadAll() {
    try {
      setLoading(true);
      setError(null);
      const [r, p] = await Promise.all([getAllRoles(), getAllPermissions()]);
      setRoles(r);
      setPermissions(p);
      if (r.length > 0) setPermRole(r[0].name);
    } catch (e) {
      setError("Kunne ikke hente data fra serveren.");
    } finally {
      setLoading(false);
    }
  }

  // ===== ROLES =====

  async function handleCreateRole(e) {
    e.preventDefault();
    if (!newRoleName.trim()) return;
    try {
      setError(null);
      const created = await createRole(newRoleName.trim().toUpperCase());
      setRoles((prev) => [...prev, created]);
      setNewRoleName("");
      flash("Rolle oprettet: " + created.name);
    } catch (e) {
      setError(e?.response?.data?.msg || "Kunne ikke oprette rolle.");
    }
  }

  async function handleDeleteRole(id, name) {
    if (!confirm(`Slet rollen "${name}"? Dette fjerner også alle tilhørende permissions.`)) return;
    try {
      setError(null);
      await deleteRole(id);
      setRoles((prev) => prev.filter((r) => r.id !== id));
      setPermissions((prev) => prev.filter((p) => p.role !== name));
      flash("Rolle slettet.");
    } catch (e) {
      setError(e?.response?.data?.msg || "Kunne ikke slette rolle.");
    }
  }

  // ===== PERMISSIONS =====

  async function handleAddPermission(e) {
    e.preventDefault();
    if (!permPath.trim() || !permRole) return;
    try {
      setError(null);
      const created = await addPermission(permMethod, permPath.trim(), permRole);
      setPermissions((prev) => [...prev, created]);
      setPermPath("");
      flash(`Tilladelse tilføjet: ${permMethod} ${permPath.trim()} → ${permRole}`);
    } catch (e) {
      setError(e?.response?.data?.msg || "Kunne ikke tilføje tilladelse.");
    }
  }

  async function handleDeletePermission(id) {
    try {
      setError(null);
      await deletePermission(id);
      setPermissions((prev) => prev.filter((p) => p.id !== id));
      flash("Tilladelse fjernet.");
    } catch (e) {
      setError(e?.response?.data?.msg || "Kunne ikke fjerne tilladelse.");
    }
  }

  function flash(msg) {
    setSuccess(msg);
    setTimeout(() => setSuccess(null), 3000);
  }

  // ===== RENDER =====

  if (loading) {
    return (
      <div className="d-flex justify-content-center mt-5">
        <Spinner animation="border" />
      </div>
    );
  }

  return (
    <div>
      <h3 className="mb-4">Rollestyring</h3>

      {error && <Alert variant="danger" onClose={() => setError(null)} dismissible>{error}</Alert>}
      {success && <Alert variant="success">{success}</Alert>}

      <Row className="g-4">
        {/* ===== VENSTRE: ROLLER ===== */}
        <Col md={4}>
          <Card className="shadow-sm h-100">
            <Card.Header className="fw-semibold">Roller</Card.Header>
            <Card.Body>
              {/* Eksisterende roller */}
              <div className="mb-3">
                {roles.map((r) => (
                  <div
                    key={r.id}
                    className="d-flex justify-content-between align-items-center mb-2"
                  >
                    <Badge bg="secondary" className="px-3 py-2 fs-6">
                      {r.name}
                    </Badge>
                    <Button
                      size="sm"
                      variant="outline-danger"
                      onClick={() => handleDeleteRole(r.id, r.name)}
                    >
                      Slet
                    </Button>
                  </div>
                ))}
              </div>

              {/* Opret ny rolle */}
              <hr />
              <Form onSubmit={handleCreateRole}>
                <Form.Label className="fw-semibold">Opret ny rolle</Form.Label>
                <div className="d-flex gap-2">
                  <Form.Control
                    placeholder="f.eks. NURSE"
                    value={newRoleName}
                    onChange={(e) => setNewRoleName(e.target.value.toUpperCase())}
                  />
                  <Button type="submit" variant="dark" disabled={!newRoleName.trim()}>
                    Opret
                  </Button>
                </div>
              </Form>
            </Card.Body>
          </Card>
        </Col>

        {/* ===== HØJRE: PERMISSIONS ===== */}
        <Col md={8}>
          <Card className="shadow-sm">
            <Card.Header className="fw-semibold">Endpoint Tilladelser</Card.Header>
            <Card.Body>
              {/* Tilføj ny permission */}
              <Form onSubmit={handleAddPermission} className="mb-4">
                <Row className="g-2 align-items-end">
                  <Col xs={2}>
                    <Form.Label className="small">Metode</Form.Label>
                    <Form.Select
                      value={permMethod}
                      onChange={(e) => setPermMethod(e.target.value)}
                    >
                      {HTTP_METHODS.map((m) => (
                        <option key={m}>{m}</option>
                      ))}
                    </Form.Select>
                  </Col>
                  <Col xs={5}>
                    <Form.Label className="small">Sti</Form.Label>
                    <Form.Control
                      placeholder="/residents/"
                      value={permPath}
                      onChange={(e) => setPermPath(e.target.value)}
                    />
                  </Col>
                  <Col xs={3}>
                    <Form.Label className="small">Rolle</Form.Label>
                    <Form.Select
                      value={permRole}
                      onChange={(e) => setPermRole(e.target.value)}
                    >
                      {roles.map((r) => (
                        <option key={r.id} value={r.name}>{r.name}</option>
                      ))}
                    </Form.Select>
                  </Col>
                  <Col xs={2}>
                    <Button
                      type="submit"
                      variant="dark"
                      className="w-100"
                      disabled={!permPath.trim() || !permRole}
                    >
                      Tilføj
                    </Button>
                  </Col>
                </Row>
              </Form>

              {/* Permissions tabel */}
              {permissions.length === 0 ? (
                <p className="text-muted">Ingen tilladelser endnu.</p>
              ) : (
                <Table hover size="sm" responsive>
                  <thead className="table-dark">
                    <tr>
                      <th style={{ width: "80px" }}>Metode</th>
                      <th>Sti</th>
                      <th style={{ width: "120px" }}>Rolle</th>
                      <th style={{ width: "60px" }}></th>
                    </tr>
                  </thead>
                  <tbody>
                    {permissions.map((p) => (
                      <tr key={p.id}>
                        <td>
                          <Badge bg={METHOD_COLORS[p.method] ?? "secondary"}>
                            {p.method}
                          </Badge>
                        </td>
                        <td>
                          <code className="text-white">{p.path}</code>
                        </td>
                        <td>
                          <span className="text-muted">{p.role}</span>
                        </td>
                        <td>
                          <Button
                            size="sm"
                            variant="outline-danger"
                            onClick={() => handleDeletePermission(p.id)}
                          >
                            &times;
                          </Button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </Table>
              )}
            </Card.Body>
          </Card>
        </Col>
      </Row>
    </div>
  );
}
