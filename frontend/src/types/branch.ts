/** Head Office or one of the company's branches, with how many people belong to it. */
export interface Branch {
  id: string;
  code: string;
  name: string;
  address: string;
  city: string | null;
  district: string | null;
  state: string | null;
  contactPhone: string | null;
  openedOn: string | null;
  headOffice: boolean;
  active: boolean;
  createdAt: string;
  staff: number;
  investors: number;
}

/** The branch someone belongs to. */
export interface BranchRef {
  id: string;
  name: string;
  active: boolean;
}

/** Where the signed-in employee works; Head Office employees see every branch. */
export interface MyBranches {
  headOffice: boolean;
  branches: BranchRef[];
}

/** An investor's time at one branch; {@code to} is null while they belong there. */
export interface InvestorBranchPeriod {
  branch: string;
  from: string;
  to: string | null;
  assignedBy: string | null;
  reason: string | null;
}
