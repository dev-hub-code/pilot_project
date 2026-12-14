import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { PageHeader } from "@/components/ui/page-header";
import { StatGrid } from "@/components/ui/stat-grid";
import { BreachForm, BreachRetryForm, BreachSendPanel } from "@/features/admin/breach-forms";
import { BackendError } from "@/lib/server/backend-client";
import { authFetch } from "@/lib/server/auth/session";
import type { BreachView } from "@/types/privacy";
import { formatDateTime } from "@/utils/format";

export const metadata: Metadata = { title: "Breach notice" };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export default async function BreachNoticePage({ params }: PageProps<"/platform/breach-notices/[id]">) {
  const denied = await deniedUnlessInMenu("/platform/breach-notices");
  if (denied) return denied;
  const { id } = await params;
  if (!UUID.test(id)) notFound();
  let breach: BreachView;
  try {
    breach = await authFetch<BreachView>(`/api/v1/admin/breach-notices/${id}`);
  } catch (error) {
    if (error instanceof BackendError && error.status === 404) notFound();
    throw error;
  }
  const { notice, sentAt } = breach;
  const waiting = breach.recipients - breach.sent - breach.failed;

  return (
    <div className="space-y-6">
      <PageHeader title={notice.title} description={`Detailed report to the Data Protection Board due by ${formatDateTime(breach.boardDueAt)}.`} />
      {sentAt ? (
        <>
          <StatGrid label="Delivery" stats={[
            { label: "Emailed", value: `${breach.sent} of ${breach.recipients}`, note: `Sent by ${breach.sentByName}, ${formatDateTime(sentAt)}` },
            { label: "Waiting", value: waiting, note: waiting > 0 ? "Being sent now, or tried again soon. Reload to update." : "No one" },
            { label: "Failed", value: breach.failed, note: breach.failed > 0 ? "After several tries" : "No one" },
          ]} />
          {breach.failed > 0 && <BreachRetryForm id={id} failed={breach.failed} />}
          <Card title="What they were told">
            <dl className="space-y-4 text-sm">
              {([["What happened", notice.whatHappened], ["What it may mean for you", notice.consequences], ["What we are doing", notice.ourMeasures],
                ["What you can do", notice.yourSteps], ["Who to ask", notice.contact]] as const).map(([label, text]) => (
                <div key={label}><dt className="font-medium">{label}</dt><dd className="whitespace-pre-line text-muted wrap-anywhere">{text}</dd></div>
              ))}
            </dl>
          </Card>
        </>
      ) : (
        <div className="grid items-start gap-6 xl:grid-cols-[2fr_1fr]">
          <Card title="Draft"><BreachForm id={id} notice={notice} /></Card>
          <Card title="Send"><BreachSendPanel id={id} recipients={breach.recipients} /></Card>
        </div>
      )}
    </div>
  );
}
