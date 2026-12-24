import { z } from "zod";
import { phoneCountry, validPhone } from "./phone";

/** Null when none was chosen: Head Office, or a branch employee's only branch. */
const branchId = z.string().transform((v) => v || null);

/** A network investor made by an administrator. Client-side mirror; the backend is authoritative. */
export const investorSchema = z.object({
  firstName: z.string().trim().min(1, "Enter a first name").max(100),
  lastName: z.string().trim().min(1, "Enter a last name").max(100),
  email: z.email("Enter a valid email address").max(254),
  phone: z.string().trim().min(1, "Enter their mobile number").max(30),
  phoneCountry,
  referralCode: z.string().trim()
    .regex(/^[^a-z]*$/, "Referral codes are in capital letters")
    .regex(/^([2-9A-HJ-NP-Z]{8})?$/, "Referral codes are 8 capital letters and digits"),
  signupsJoinNetwork: z.boolean(),
  branchId,
}).superRefine(validPhone(true));

/** An invitation any employee sends a client, to open their own network investor account. */
export const inviteInvestorSchema = z.object({
  email: z.email("Enter a valid email address").max(254),
  firstName: z.string().trim().min(1, "Enter their first name").max(100),
  lastName: z.string().trim().min(1, "Enter their last name").max(100),
  signupsJoinNetwork: z.boolean(),
  branchId,
});

/** An administrator switches an investor between online and network. */
export const investorTypeSchema = z.object({
  investorType: z.enum(["ONLINE", "NETWORK"], "Choose online or network"),
  signupsJoinNetwork: z.boolean(),
  branchId,
  reason: z.string().trim().min(3, "Give a reason").max(500),
});
