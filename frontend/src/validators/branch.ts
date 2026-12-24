import { z } from "zod";

const optional = z.string().trim().max(100).transform((v) => v || null);

/** Client-side mirror of the backend's branch validation; the backend is authoritative. */
export const branchSchema = z.object({
  code: z.string().trim().toUpperCase().regex(/^[A-Z0-9][A-Z0-9-]{1,19}$/, "Use 2 to 20 letters, digits or hyphens, e.g. BR001"),
  name: z.string().trim().min(1, "Enter the branch's name").max(100),
  address: z.string().trim().min(1, "Enter the address").max(500),
  city: optional,
  district: optional,
  state: optional,
  contactPhone: z.string().trim().regex(/^[+0-9 ()-]{0,20}$/, "Enter a phone number").transform((v) => v || null),
  openedOn: z.string().transform((v) => v || null),
});
