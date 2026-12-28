import { z } from "zod";

export const staffSchema = z.object({
  email: z.email("Enter a valid email address").max(254),
  firstName: z.string().trim().min(1, "Enter a first name").max(100),
  lastName: z.string().trim().min(1, "Enter a last name").max(100),
  roles: z.array(z.string()).min(1, "Choose their job").max(20),
  /** Only for branch jobs, which need at least one. */
  branches: z.array(z.string()).max(200),
  office: z.enum(["HEAD_OFFICE", "BRANCH"]),
  managerId: z.string().transform((v) => v || null),
}).refine((s) => s.office !== "BRANCH" || s.branches.length > 0, { path: ["branches"], message: "Choose at least one branch" });
