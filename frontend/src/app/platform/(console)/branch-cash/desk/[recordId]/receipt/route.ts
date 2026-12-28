import { NextResponse } from "next/server";
import { isUuid } from "@/lib/server/routes/document-proxy";
import { proxyReport } from "@/lib/server/routes/report-proxy";

/** The receipt for cash taken from, paid to or handed back to an investor (PDF). */
export async function GET(_request: Request, { params }: RouteContext<"/platform/branch-cash/desk/[recordId]/receipt">) {
  const { recordId } = await params;
  if (!isUuid(recordId)) return new NextResponse(null, { status: 404 });
  return proxyReport(`/api/v1/admin/branch-cash/desk-records/${recordId}/receipt`);
}
