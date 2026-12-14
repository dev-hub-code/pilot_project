"use client";

import { saveTermsAction } from "./terms-actions";
import { WordingForm } from "./wording-form";

/** Edits the terms and conditions. */
export function TermsForm({ title, body }: { title: string; body: string }) {
  return <WordingForm title={title} body={body} save={saveTermsAction} saveLabel="Save as new version"
    confirm="Save these terms? The Terms & conditions page shows them at once, and everyone signing up from now on accepts them. Existing accounts keep the version they accepted." />;
}
