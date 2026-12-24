import { cache } from "react";
import { authFetch } from "@/lib/server/auth/session";
import type { MyBranches } from "@/types/branch";

/** Where the signed-in employee works, once per request. For what to show only: the API limits what they see. */
export const myBranches = cache(() => authFetch<MyBranches>("/api/v1/admin/branches/mine"));
