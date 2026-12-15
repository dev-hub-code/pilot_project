import { AppHeader } from "@/components/layout/app-header";
import { BackButton } from "@/components/layout/back-button";
import { Breadcrumbs } from "@/components/layout/breadcrumbs";
import { navSections } from "@/components/layout/nav-sections";
import { SideNav } from "@/components/layout/side-nav";
import { authFetch, type Session } from "@/lib/server/auth/session";
import { StoreProvider } from "@/store/store-provider";

/** The signed-in frame: the header across the top, the menu down the left, and the page beside it. */
export async function AppShell({ session, home, mainClassName = "", children }: {
  session: Session;
  /** Where the back button goes when there is no page to go back to. */
  home: string;
  mainClassName?: string;
  children: React.ReactNode;
}) {
  // The badge is a convenience: a failure here must never break the page.
  const unread = await authFetch<{ unread: number }>("/api/v1/notifications/unread-count").then((r) => r.unread, () => 0);
  // Only what client components need; the session id stays on the server.
  const clientSession = {
    userId: session.userId,
    roles: session.roles,
    permissions: session.permissions,
    passwordChangeRequired: session.passwordChangeRequired,
    expiresAt: session.expiresAt,
  };
  return (
    <StoreProvider session={clientSession} unread={unread}>
      <AppHeader session={session} />
      <div className="flex flex-1">
        <SideNav sections={navSections(session.permissions)} />
        <div className="flex min-w-0 flex-1 flex-col">
          {home === "/platform" ? <Breadcrumbs sections={navSections(session.permissions)} /> : <BackButton home={home} />}
          <main className={`mx-auto w-full max-w-7xl flex-1 px-4 pt-5 pb-10 sm:px-6 ${mainClassName}`}>{children}</main>
        </div>
      </div>
    </StoreProvider>
  );
}
