import { createReadStream } from "node:fs";
import { stat } from "node:fs/promises";
import { Readable } from "node:stream";
import { ANDROID_FILES, type AndroidFile, androidFilePath } from "@/lib/server/android-app";

/**
 * The Android app and its release description. On the server Caddy serves /downloads straight from disk; this route
 * serves the same files when the site runs on its own (development, or without Caddy in front).
 */
export async function GET(_request: Request, { params }: RouteContext<"/downloads/[file]">) {
  const { file } = await params;
  if (!Object.hasOwn(ANDROID_FILES, file)) return new Response(null, { status: 404 });
  const name = file as AndroidFile;
  const location = androidFilePath(name);
  if (!location) return new Response(null, { status: 404 });
  let size: number;
  try {
    size = (await stat(location)).size;
  } catch {
    return new Response(null, { status: 404 });
  }
  const headers = new Headers({
    "Content-Type": ANDROID_FILES[name],
    "Content-Length": String(size),
    "X-Content-Type-Options": "nosniff",
    // The description must always be current, so installed apps see a new release; the APK is replaced in place.
    "Cache-Control": name === "android.json" ? "no-cache" : "public, max-age=300",
  });
  if (name === "sealease.apk") headers.set("Content-Disposition", 'attachment; filename="SeaLease.apk"');
  return new Response(Readable.toWeb(createReadStream(location)) as ReadableStream, { headers });
}
