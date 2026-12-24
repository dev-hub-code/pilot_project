import { z } from "zod";
import { phoneCountry, validPhone } from "./phone";
import { privacyAgreed, privacyFields } from "./privacy";
import { CURRENCY } from "@/lib/currency";
import { zonedInputToIso } from "@/lib/time-zone";

/** Client-side mirrors of the backend's lead validation; the backend is authoritative. */
const optional = (max: number) => z.string().trim().max(max).optional().transform((v) => v || undefined);
const phone = z.string().trim().max(30).optional().transform((v) => v || undefined);
const country = z.string().trim().optional().transform((v) => v || undefined)
  .pipe(z.string().regex(/^[A-Z]{2}$/).optional());
const interest = z.enum(["STANDALONE", "UNSURE"]);

export const interestSchema = z.object({
  firstName: z.string().trim().min(1, "Enter your first name").max(100),
  lastName: optional(100),
  email: z.email("Enter a valid email address").max(254),
  phone: z.string().trim().min(1, "Enter your phone number").max(30),
  phoneCountry: z.string({ message: "Choose the phone number's country" }).regex(/^[A-Z]{2}$/, "Choose the phone number's country"),
  country: z.string({ message: "Choose your country" }).trim().regex(/^[A-Z]{2}$/, "Choose your country"),
  interest,
  message: optional(2000),
  consent: z.literal("on", { message: "Please agree so we can contact you" }),
  website: z.string().max(200).optional(),
  ...privacyFields,
}).superRefine(validPhone(false)).superRefine(privacyAgreed);

export const leadSchema = z.object({
  firstName: z.string().trim().min(1, "Enter a first name").max(100),
  lastName: optional(100),
  email: z.string().trim().optional().transform((v) => v || undefined).pipe(z.email("Enter a valid email").max(254).optional()),
  phone,
  phoneCountry,
  country,
  interest,
  estimatedAmount: z.string().trim().optional().transform((v) => v || undefined)
    .pipe(z.string().regex(/^\d{1,13}(\.\d{1,2})?$/, "Up to 2 decimals").optional()),
  /** Not a form field: estimates are in the platform currency (rupees). */
  estimatedCurrency: z.string().optional(),
  /** datetime-local input, read in the display time zone. */
  nextFollowUpAt: z.string().trim().optional()
    .transform((v) => (v ? zonedInputToIso(v) : undefined))
    .pipe(z.iso.datetime("Enter a valid date and time").optional()),
  /** Empty for Head Office, or a branch employee's only branch. */
  branchId: z.string().trim().optional().transform((v) => v || undefined).pipe(z.uuid().optional()),
  ownerId: z.string().trim().optional().transform((v) => v || undefined).pipe(z.uuid().optional()),
}).refine((d) => d.email || d.phone, { path: ["email"], message: "Give an email address or a phone number" })
  .superRefine(validPhone(false))
  .transform((d) => ({ ...d, estimatedCurrency: d.estimatedAmount ? CURRENCY : undefined }));

export const stageSchema = z.object({
  stage: z.enum(["NEW", "CONTACTED", "QUALIFIED", "PROPOSAL", "WON", "LOST"]),
  reason: optional(500),
}).refine((d) => d.stage !== "LOST" || d.reason, { path: ["reason"], message: "Say why the lead was lost" });

export const activitySchema = z.object({
  type: z.enum(["NOTE", "CALL", "EMAIL", "MEETING"]),
  body: z.string().trim().min(1, "Write something").max(4000),
});
