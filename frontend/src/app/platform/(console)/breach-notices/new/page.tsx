import type { Metadata } from "next";
import { deniedUnlessInMenu } from "@/components/layout/page-access";
import { Card } from "@/components/ui/card";
import { PageHeader } from "@/components/ui/page-header";
import { BreachForm } from "@/features/admin/breach-forms";

export const metadata: Metadata = { title: "Write a breach notice" };

export default async function NewBreachNoticePage() {
  const denied = await deniedUnlessInMenu("/platform/breach-notices");
  if (denied) return denied;
  return (
    <div className="space-y-6">
      <PageHeader title="Write a breach notice" description="Saving keeps a draft. Nobody is emailed until you send it." />
      <div className="max-w-3xl"><Card><BreachForm id={null} /></Card></div>
    </div>
  );
}
