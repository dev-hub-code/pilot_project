/** Mirrors backend CurrentUserResponse. */
export interface CurrentUser {
  id: string;
  /** The readable ID ("SL03500"). */
  userCode: string;
  email: string;
  firstName: string;
  lastName: string;
  status: string;
  roles: string[];
  permissions: string[];
  /** False until the user confirms their email address; they can sign in meanwhile. */
  emailVerified: boolean;
  /** A demo account: its own pages show dummy figures, and it is never paid out. */
  demo: boolean;
}

/** Mirrors backend RoleResponse. */
export interface Role {
  id: string;
  name: string;
  description: string;
  system: boolean;
  protectedRole: boolean;
  /** Its holders see only the branches they work at. */
  branchRole: boolean;
  /** Replaced by a newer role: kept by those who have it, given to nobody new. */
  retired: boolean;
  departmentId: string | null;
  employees: number;
  permissions: string[];
  version: number;
}
