import { useEffect, useState } from "react";
import { Container, Nav, Navbar, Button } from "react-bootstrap";
import { Routes, Route, Link, Navigate, useNavigate } from "react-router-dom";

import Home from "./pages/Home";
import About from "./pages/About";
import Contact from "./pages/Contact";
import CalendarPage from "./pages/CalendarPage.jsx";
import SnackProvider from "./components/SnackProvider.jsx";
import Login from "./pages/Login.jsx";
import NotFound from "./pages/NotFound.jsx";
import ResidentOverview from "./pages/residentOverview.jsx";
import CreateJournalPage from "./pages/CreateJournalPage";
import JournalOverviewPage from "./pages/JournalOverviewPage";
import ShowJournalDetails from "./components/Journal/ShowJournalDetails";
import CreateResidentPage from "./pages/CreateResidentPage";
import CreateUser from "./pages/(worker)/CreateUser";
import LinkResidets from "./pages/(worker)/LinkResidents";
import ShiftCreatePage from "./pages/ShiftCreatePage.jsx";
import MedicationPage from "./pages/MedicationPage.jsx";
import MessagePage from "./pages/(worker)/MessagePage.jsx";
import Admin from "./pages/Admin.jsx";
import RoleManagementPage from "./pages/RoleManagementPage.jsx";

import {
  getToken,
  getCurrentUser,
  logout,
  onAuthChanged,
} from "./services/auth";
import { usePermissions, clearPermissionCache } from "./hooks/usePermissions";
import ResidentDetailsPage from "./pages/ResidentDetailsPage.jsx";
import EditResidentPage from "./pages/EditResidentPage.jsx";

// Helper
function readAuth() {
  return {
    token: getToken(),
    user: getCurrentUser(),
  };
}

function PrivateRoute({ children, requiredPermission }) {
  const { token } = readAuth();
  const { can } = usePermissions();

  if (!token) return <Navigate to="/login" replace />;

  if (requiredPermission) {
    const { method, path } = requiredPermission;
    if (!can(method, path)) return null;
  }

  return children;
}

export default function App() {
  const navigate = useNavigate();
  const [{ token, user }, setAuth] = useState(readAuth());
  const { can, loaded } = usePermissions();

  const [journals, setJournals] = useState([]);

  // Listen for login/logout
  useEffect(() => {
    const handle = () => setAuth(readAuth());
    const unsubscribe = onAuthChanged(handle);
    window.addEventListener("storage", handle);
    return () => {
      unsubscribe();
      window.removeEventListener("storage", handle);
    };
  }, []);

  const handleLogout = () => {
    clearPermissionCache();
    logout();
    navigate("/login", { replace: true });
  };

  return (
    <>
      <Navbar bg="dark" variant="dark" expand="lg">
        <Container>
          <Navbar.Brand as={Link} to={token ? "/calendar" : "/login"}>
            Carebridge
          </Navbar.Brand>

          {token && loaded && (
            <Nav className="me-auto">
              <Nav.Link as={Link} to="/">
                Dashboard
              </Nav.Link>

              {can("GET", "/events/") && (
                <Nav.Link as={Link} to="/calendar">
                  Calendar
                </Nav.Link>
              )}

              {can("GET", "/residents/") && (
                <Nav.Link as={Link} to="/resident-overview">
                  Resident Overview
                </Nav.Link>
              )}

              {/* TODO: Skal diskuteres med gruppen om det skal være en ting */}
              {/* <Nav.Link as={Link} to="/journal-overview">
                Journal Oversigt
              </Nav.Link> */}

              {can("GET", "/medication-charts/{chartId}") && (
                <Nav.Link as={Link} to="/medication">
                  Medication
                </Nav.Link>
              )}

              {can("POST", "/residents/create") && (
                <Nav.Link as={Link} to="/create-resident">
                  Opret Resident
                </Nav.Link>
              )}

              {can("POST", "/auth/register") && (
                <Nav.Link as={Link} to="/admin/create-user">
                  Opret Bruger
                </Nav.Link>
              )}

              {can("DELETE", "/users/{id}") && (
                <Nav.Link as={Link} to="/admin">
                  Admin
                </Nav.Link>
              )}

              {can("POST", "/roles/") && (
                <Nav.Link as={Link} to="/admin/roles">
                  Rollestyring
                </Nav.Link>
              )}

              {can("GET", "/messages/") && (
                <Nav.Link as={Link} to="/message-page">
                  Beskeder
                </Nav.Link>
              )}
            </Nav>
          )}
          <Nav className="align-items-center">
            {token ? (
              <>
                {user?.name && (
                  <Navbar.Text className="me-3 fw-semibold">
                    {user.name}
                  </Navbar.Text>
                )}
                <Button
                  size="sm"
                  variant="outline-light"
                  onClick={handleLogout}
                >
                  Logout
                </Button>
              </>
            ) : (
              <Nav.Link as={Link} to="/login">
                Login
              </Nav.Link>
            )}
          </Nav>
        </Container>
      </Navbar>

      {/* Routes */}
      <SnackProvider>
        <Container className="mt-4">
          <Routes>
            <Route
              path="/"
              element={
                token ? (
                  <Home /> // Hvis logget ind (token er sandt), vis Home-komponenten
                ) : (
                  <Navigate to="/login" replace />
                ) // Hvis ikke logget ind, omdiriger til /login
              }
            />

            <Route
              path="/calendar"
              element={
                <PrivateRoute>
                  <CalendarPage />
                </PrivateRoute>
              }
            />

            <Route
              path="/resident-overview"
              element={
                <PrivateRoute>
                  <ResidentOverview />
                </PrivateRoute>
              }
            />
            <Route
              path="/medication"
              element={
                <PrivateRoute requiredPermission={{ method: "GET", path: "/medication-charts/{chartId}" }}>
                  <MedicationPage />
                </PrivateRoute>
              }
            />
            <Route
              path="/create-resident"
              element={
                <PrivateRoute requiredPermission={{ method: "POST", path: "/residents/create" }}>
                  <CreateResidentPage />
                </PrivateRoute>
              }
            />

            <Route
              path="/residents/edit/:id"
              element={
                <PrivateRoute requiredPermission={{ method: "PUT", path: "/residents/{id}" }}>
                  <EditResidentPage />
                </PrivateRoute>
              }
            />
            <Route
              path="/residents/:id"
              element={
                <PrivateRoute>
                  <ResidentDetailsPage />
                </PrivateRoute>
              }
            />
            <Route
              path="/message-page"
              element={
                <PrivateRoute requiredPermission={{ method: "GET", path: "/messages/" }}>
                  <MessagePage />
                </PrivateRoute>
              }
            />
            <Route
              path="/admin"
              element={
                <PrivateRoute requiredPermission={{ method: "DELETE", path: "/users/{id}" }}>
                  <Admin />
                </PrivateRoute>
              }
            />

            {/* Journal Pages */}
            <Route
              path="/residents/:id/create-journal"
              element={
                <PrivateRoute>
                  <CreateJournalPage addJournal={setJournals} />
                </PrivateRoute>
              }
            />
            {/* TODO: Skal diskuteres med gruppen om det skal være en ting */}
            {/* <Route
              path="/journal-overview"
              element={<JournalOverviewPage journals={journals} />}
            /> */}
            <Route
              path="/journal/:journalId"
              element={<ShowJournalDetails journals={journals} />}
            />
            <Route
              path="/admin/roles"
              element={
                <PrivateRoute requiredPermission={{ method: "POST", path: "/roles/" }}>
                  <RoleManagementPage />
                </PrivateRoute>
              }
            />

            <Route path="/about" element={<About />} />
            <Route path="/contact" element={<Contact />} />
            <Route path="/admin/create-user" element={<CreateUser />} />
            <Route path="/login" element={token ? <Navigate to="/" replace /> : <Login />} />

            <Route
              path="/shifts/create"
              element={
                <PrivateRoute requiredPermission={{ method: "POST", path: "/shifts/" }}>
                  <ShiftCreatePage />
                </PrivateRoute>
              }
            />

            <Route path="*" element={<NotFound />} />
          </Routes>
        </Container>
      </SnackProvider>
    </>
  );
}
