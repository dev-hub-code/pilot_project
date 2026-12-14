import Link from "next/link";

/**
 * Agreement to the privacy notice, on its own and never ticked in advance: the law wants it separate from the terms.
 * Posts the version shown, so the record is of what the person actually saw.
 */
export function PrivacyConsent({ id, version, checked, error, children }: {
  id: string;
  version: number;
  checked?: boolean;
  error?: string;
  /** What is agreed to, ending just before the link to the notice. */
  children: React.ReactNode;
}) {
  return (
    <div className="space-y-1">
      <input type="hidden" name="privacyNoticeVersion" value={version} />
      <label className="flex items-start gap-3 text-sm">
        <input type="checkbox" name="agreePrivacy" className="mt-1 size-4 shrink-0 accent-gold" defaultChecked={checked}
          aria-invalid={error ? true : undefined} aria-describedby={error ? `${id}-error` : undefined} />
        <span>
          {children}{" "}
          <Link href="/privacy" target="_blank" className="font-medium underline decoration-gold decoration-2 underline-offset-4 hover:text-gold-text">
            Privacy notice
          </Link>
        </span>
      </label>
      {error && <p id={`${id}-error`} className="text-xs text-rose-600 dark:text-rose-400">{error}</p>}
    </div>
  );
}
