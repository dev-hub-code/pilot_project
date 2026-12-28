import { redirect } from "next/navigation";

/** Finance tasks are now the Processing stage of withdrawals; old links keep their filters. */
export default async function FinanceTasksPage({ searchParams }: PageProps<"/platform/finance-tasks">) {
  const query = new URLSearchParams({ stage: "processing" });
  for (const [key, value] of Object.entries(await searchParams)) {
    if (typeof value === "string" && key !== "stage") query.set(key, value);
  }
  redirect(`/platform/withdrawals?${query}`);
}
