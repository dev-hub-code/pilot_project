import { z } from "zod";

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
