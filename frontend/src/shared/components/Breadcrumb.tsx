
import { Link, useLocation } from "react-router-dom";
import { ChevronRight, Home } from "lucide-react";

const pageNames: Record<string, string> = {
  admin: "Admin",
  operator: "Operator",
  dashboard: "Dashboard",
  products: "Products",
  machines: "Machines",
};

export default function Breadcrumb() {
  const location = useLocation();

  const segments = location.pathname
    .split("/")
    .filter(Boolean);

  const homePath = segments[0] === "operator"
    ? "/operator/dashboard"
    : "/admin/dashboard";

  const crumbs = segments
    .map((segment, index) => ({
      segment,
      path: "/" + segments.slice(0, index + 1).join("/"),
    }))
    .filter(({ segment }) => !/^\d+$/.test(segment));

  return (
    <nav
      aria-label="Breadcrumb"
      className="fv-breadcrumb"
    >
      <Link to={homePath} aria-label="Dashboard">
        <Home size={16} />
      </Link>

      {crumbs.map((crumb, index) => {
        const isLast = index === crumbs.length - 1;

        return (
          <span className="fv-breadcrumb-item" key={crumb.path}>
            <ChevronRight size={15} />

            {isLast ? (
              <span
                className="fv-breadcrumb-current"
                aria-current="page"
              >
                {pageNames[crumb.segment] ?? crumb.segment}
              </span>
            ) : (
              <Link to={crumb.path}>
                {pageNames[crumb.segment] ?? crumb.segment}
              </Link>
            )}
          </span>
        );
      })}
    </nav>
  );
}
