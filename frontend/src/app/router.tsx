import { lazy, Suspense } from "react";
import { createBrowserRouter, Navigate } from "react-router-dom";

import AdminLayout from "../layouts/adminLayout";
import OperatorLayout from "../layouts/operatorLayout";

import ProtectedRoute from "./guards/ProtectedRoute";
import RequireRole from "./guards/RequireRole";

import LoginPage from "../features/auth/LoginPage";
import { AdminDashboardPage } from "../features/admin/pages/AdminDashboardPage";
import { ProductListPage } from "../features/products/pages/ProductListPage";
import { ROUTES } from "../shared/constants/routes";
import KioskSimulator from "../features/kiosk/KioskSimulator";
import MachineSlotsPage from "../features/slots/pages/MachineSlotsPage";
import { ColdChainMonitorPage } from "../features/coldchain/ColdChainMonitorPage";
import { OrderManagementPage } from "../features/orders/pages/OrderManagementPage";

import { SpoilageReportPage } from "../features/reports/pages/SpoilageReportPage";
import { AuditLogsPage } from "../features/audit/pages/AuditLogsPage";
import { BatchManagementPage } from "../features/batches/pages/BatchManagementPage";
import { RestockWizardPage } from "../features/restock/pages/RestockWizardPage";
import { RestockHistoryPage } from "../features/restock/pages/RestockHistoryPage";
import { OperatorMachinesPage } from "../features/slots/pages/OperatorMachinesPage";
import { OperatorAlertsPage } from "../features/alerts/pages/OperatorAlertsPage";
import { UserManagementPage } from "../features/users/pages/UserManagementPage";

const FleetDashboard = lazy(
  () => import("../features/fleet/pages/FleetDashboard.jsx")
);

export const router = createBrowserRouter([
  {
    path: "/",
    element: <Navigate to="/login" replace />,
  },
  {
    path: "/login",
    element: <LoginPage />,
  },
  {
    path: "/kiosk-simulator",
    element: <KioskSimulator />,
  },
  {
    path: "/403",
    element: (
      <div style={{ padding: 40, textAlign: "center" }}>
        <h1>403 - Access Denied</h1>
        <p>Bạn không có quyền truy cập trang này.</p>
      </div>
    ),
  },
  {
    element: <ProtectedRoute />,
    children: [
      {
        element: <RequireRole allowedRoles={["ADMIN"]} />,
        children: [
          {
            path: ROUTES.ADMIN.ROOT,
            element: <AdminLayout />,
            children: [
              {
                index: true,
                element: <Navigate to="dashboard" replace />,
              },
              {
                path: "dashboard",
                element: <AdminDashboardPage />,
              },
              {
                path: "orders",
                element: <OrderManagementPage />,
              },
              {
                path: "products",
                element: <ProductListPage />,
              },
              {
                path: "batches",
                element: <BatchManagementPage />,
              },
              {
                path: "restock",
                element: <RestockWizardPage />,
              },
              {
                path: "restock/history",
                element: <RestockHistoryPage />,
              },
              {
                path: "reports/spoilage",
                element: <SpoilageReportPage />,
              },
              {
                path: "audit-logs",
                element: <AuditLogsPage />,
              },
              {
                path: "users",
                element: <UserManagementPage />,
              },
              {
                path: "machines",
                element: (
                  <Suspense fallback={<div>Đang tải danh sách máy...</div>}>
                    <FleetDashboard />
                  </Suspense>
                ),
              },
              {
                path: "machines/:machineId/slots",
                element: <MachineSlotsPage />,
              },
              {
                path: "machines/:id/coldchain",
                element: <ColdChainMonitorPage />,
              },
            ],
          },
        ],
      },
      {
        element: <RequireRole allowedRoles={["OPERATOR"]} />,
        children: [
          {
            path: "/operator",
            element: <OperatorLayout />,
            children: [
              {
                index: true,
                element: <Navigate to="/operator/batches" replace />,
              },
              {
                path: "dashboard",
                element: <Navigate to="/operator/batches" replace />,
              },
              {
                path: "batches",
                element: <BatchManagementPage />,
              },
              {
                path: "restock",
                element: <RestockWizardPage />,
              },
              {
                path: "restock/history",
                element: <RestockHistoryPage />,
              },
              {
                path: "machines",
                element: <OperatorMachinesPage />,
              },
              {
                path: "machines/:machineId/slots",
                element: <MachineSlotsPage />,
              },
              {
                path: "reports/spoilage",
                element: <SpoilageReportPage />,
              },
              {
                path: "alerts",
                element: <OperatorAlertsPage />,
              },
            ],
          },
        ],
      },
    ],
  },
  {
    path: "*",
    element: (
      <div style={{ padding: 40, textAlign: "center" }}>
        <h1>404 - Page Not Found</h1>
      </div>
    ),
  },
]);
