import { z } from "zod";
import { latestBirthDate, parseDayMonthYear } from "@/utils/format";

/** The fields PrivacyConsent posts; both are missing while no notice is published. */
export const privacyFields = {
  privacyNoticeVersion: z.string().optional().transform((v) => (v ? Number(v) : undefined)).pipe(z.number().int().positive().optional()),
  agreePrivacy: z.string().optional(),
};

/** When the form showed a notice, its box has to be ticked. The backend checks the version itself. */
export function privacyAgreed(data: { privacyNoticeVersion?: number; agreePrivacy?: string }, ctx: z.RefinementCtx) {
  if (data.privacyNoticeVersion && data.agreePrivacy !== "on") {
    ctx.addIssue({ code: "custom", path: ["agreePrivacy"], message: "Read and agree to the privacy notice to continue" });
  }
}

const optionalText = (max: number) => z.string().trim().max(max).transform((v) => v || undefined);

/** What is wrong and its right value; a detail that is right already is left empty. */
export const correctionSchema = z.object({
  firstName: optionalText(100),
  lastName: optionalText(100),
  /** Entered as DD/MM/YYYY, sent on as YYYY-MM-DD. */
  dateOfBirth: z.string().trim().transform((value, ctx) => {
    if (!value) return undefined;
    const iso = parseDayMonthYear(value);
    if (!iso || iso >= latestBirthDate()) {
      ctx.addIssue({ code: "custom", message: "Enter a past date as DD/MM/YYYY, e.g. 15/06/1985" });
      return z.NEVER;
    }
    return iso;
  }),
  nationality: z.string().transform((v) => v || undefined).pipe(z.string().regex(/^[A-Z]{2}$/, "Select a country").optional()),
  details: optionalText(2000),
}).refine((d) => d.firstName || d.lastName || d.dateOfBirth || d.nationality,
  { path: ["firstName"], message: "Enter the right value for at least one detail" });

export const complaintSchema = z.object({ details: z.string().trim().min(1, "Tell us what went wrong").max(2000) });
export const deletionSchema = z.object({ details: optionalText(2000) });

export const nomineeSchema = z.object({
  name: z.string().trim().min(1, "Enter their full name").max(200),
  relationship: z.string().trim().min(1, "Enter how they are related to you").max(100),
  phone: optionalText(30),
  email: z.string().trim().transform((v) => v || undefined).pipe(z.email("Enter a valid email address").max(254).optional()),
}).refine((n) => n.phone || n.email, { path: ["phone"], message: "Give a phone number or an email address" });

/** A staff answer to a request. */
export const answerSchema = z.object({ response: z.string().trim().min(1, "Write the answer the person will see").max(2000) });

const told = (message: string) => z.string().trim().min(1, message).max(4000);

/** A breach notice: what the DPDP Rules, 2025 (rule 7) has it tell each person affected. */
export const breachSchema = z.object({
  title: z.string().trim().min(1, "Enter a subject for the email").max(150),
  /** From a datetime-local input, read as Indian time. */
  discoveredAt: z.string().regex(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/, "Enter when you found out").transform((v) => `${v.slice(0, 16)}:00+05:30`),
  whatHappened: told("Say what happened, how far it went and when"),
  consequences: told("Say what it may mean for them"),
  ourMeasures: told("Say what you have done about it"),
  yourSteps: told("Say what they can do to protect themselves"),
  contact: z.string().trim().min(1, "Say who answers questions, and how to reach them").max(500),
  audience: z.enum(["EVERYONE", "ACCOUNTS", "CHOSEN"], "Choose who is affected"),
  chosenEmails: z.string().max(500_000),
}).refine((b) => b.audience !== "CHOSEN" || b.chosenEmails.trim(), { path: ["chosenEmails"], message: "List the people affected" });

/** A deletion request that reached staff outside the app. */
export const recordDeletionSchema = z.object({
  channel: z.enum(["EMAIL", "PHONE", "LETTER", "IN_PERSON"], "Choose how they asked"),
  receivedOn: z.iso.date("Enter the day they asked"),
  identityCheck: z.string().trim().min(1, "Say how you checked it was them").max(1000),
});
