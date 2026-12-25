import type { Money } from "@/types/plan";
export interface DepartmentSummary {
  id: string;
  code: string;
  name: string;
  description: string;
  active: boolean;
  headUserId: string | null;
  headName: string | null;
  employees: number;
  roles: number;
  version: number;
}

export interface DepartmentDetail {
  department: DepartmentSummary;
  employees: { userId: string; name: string; email: string; primary: boolean; head: boolean; assignedAt: string }[];
  roles: { id: string; name: string; description: string; employees: number }[];
  history: { action: string; detail: string; actorName: string | null; at: string }[];
}

export interface StaffMember {
  id: string;
  name: string;
  email: string;
  status: string;
  roles: string[];
  departments: { id: string; code: string; name: string; primary: boolean }[];
  /** The branches a branch employee works at; none at Head Office. */
  branches: { id: string; name: string; active: boolean }[];
  /** Who they report to. */
  manager: { id: string; name: string } | null;
}

export interface PermissionEntry {
  code: string;
  category: string;
  description: string;
  sensitive: boolean;
  reserved: boolean;
}

export interface RoleRevision {
  revision: number;
  description: string;
  permissions: string[];
  changedBy: string | null;
  changedAt: string;
}

export interface Approval {
  id: string;
  type: "LEDGER_ADJUSTMENT" | "PAYMENT_REFUND";
  status: "PENDING" | "APPROVED" | "REJECTED";
  summary: string;
  reason: string;
  createdBy: string;
  assignedTo: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionReason: string | null;
  transactionReference: string | null;
  createdAt: string;
  /** Whose money it is. */
  investor: { id: string; code: string; name: string };
  createdByName: string;
  decidedByName: string | null;
}

/** Work waiting that the viewer may do; {@code mine} of the count are already theirs. */
export interface DashboardTask {
  key: string;
  label: string;
  count: number;
  mine: number;
  urgent: boolean;
  href: string;
}

export interface DashboardSection {
  key: string;
  title: string;
  /** A count, or an amount of money when `amount` is given. */
  metrics: { label: string; value: number; href: string; amount: Money | null }[];
}
