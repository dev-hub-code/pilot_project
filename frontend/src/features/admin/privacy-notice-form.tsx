"use client";

import { publishPrivacyNoticeAction } from "./privacy-notice-actions";
import { WordingForm } from "./wording-form";

/** Edits the privacy notice. */
export function PrivacyNoticeForm({ title, body }: { title: string; body: string }) {
  return <WordingForm title={title} body={body} save={publishPrivacyNoticeAction} saveLabel="Publish as new version"
    confirm="Publish this privacy notice? The website shows it at once, new accounts and enquiries must agree to it, and every existing investor is asked to agree when they next sign in." />;
}
