import { LinkButton } from "./link-button";

/** Shown instead of a page that does not exist, or that the viewer may not know about. */
export function NotFoundCard({ href, label }: { href: string; label: string }) {
  return (
    <div className="mx-auto w-full max-w-lg rounded-2xl border border-border bg-surface p-8 text-center shadow-sm">
      <p className="font-mono text-sm text-muted">404</p>
      <h1 className="mt-1 text-2xl font-semibold tracking-tight">Page not found</h1>
      <p className="mt-2 text-sm text-muted">The link may be wrong, or the page may have moved.</p>
      <LinkButton href={href} className="mt-6">{label}</LinkButton>
    </div>
  );
}
