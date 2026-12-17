import { NextResponse } from "next/server";
import { BackendError } from "@/lib/server/backend-client";
import { authRequest } from "@/lib/server/auth/session";

/** Everything held about the signed-in person, as a JSON file. The backend gathers, limits and audits it. */
export async function GET() {
  try {
    const upstream = await authRequest("/api/v1/users/me/privacy/export", { headers: { Accept: "application/json" } });
    return new NextResponse(upstream.body, {
      headers: {
        "Content-Type": "application/json",
        "Content-Disposition": 'attachment; filename="my-sealease-data.json"',
        "Cache-Control": "private, no-store",
        "X-Content-Type-Options": "nosniff",
      },
    });
  } catch (error) {
    if (error instanceof BackendError) {
      const message = error.status === 429 ? "You have downloaded your data several times. Please try again in an hour."
        : "Your data could not be prepared. Please try again.";
      return new NextResponse(message, { status: error.status, headers: { "Content-Type": "text/plain; charset=utf-8" } });
    }
    throw error;
  }
}
