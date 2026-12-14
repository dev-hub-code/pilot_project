import type { UserStatus } from "@/types/user";

/** What staff see for an account's status. "Closed" is an account whose data is to be deleted. */
export const ACCOUNT_STATUS_LABEL: Record<UserStatus, string> = { ACTIVE: "Active", SUSPENDED: "Suspended", DISABLED: "Closed" };

export const ACCOUNT_STATUSES = ["ACTIVE", "SUSPENDED", "DISABLED"] as const satisfies readonly UserStatus[];
