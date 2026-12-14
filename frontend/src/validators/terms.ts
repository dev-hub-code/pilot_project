import { z } from "zod";

/** Client-side mirror of the backend's checks, for the terms and the privacy notice. */
export const termsSchema = z.object({
  title: z.string().trim().min(1, "Give it a title").max(200, "At most 200 characters"),
  body: z.string().trim().min(1, "Write the wording").max(100_000, "At most 100,000 characters"),
});
