import "server-only";
import { readFile, stat } from "node:fs/promises";
import path from "node:path";
import { z } from "zod";
import { serverEnv } from "./env";

/** The files a release publishes; nothing else in the folder is ever served. */
export const ANDROID_FILES = {
  "sealease.apk": "application/vnd.android.package-archive",
  "android.json": "application/json",
} as const;

export type AndroidFile = keyof typeof ANDROID_FILES;

/**
 * What android/release.sh writes next to the APK. The app reads the same file to offer updates, so it is the one
 * description of the current release.
 */
const releaseSchema = z.object({
  versionCode: z.number().int().positive(),
  versionName: z.string().min(1).max(40),
  /** Installed versions below this must update before they can be used. */
  minVersionCode: z.number().int().positive(),
  url: z.string().min(1),
  sizeBytes: z.number().int().positive(),
  sha256: z.string().regex(/^[0-9a-f]{64}$/),
  publishedAt: z.iso.datetime({ offset: true }),
  notes: z.array(z.string().max(300)).max(20).default([]),
});

export type AndroidRelease = z.infer<typeof releaseSchema>;

/** The folder of a published file, or null when downloads are off. */
export function androidFilePath(file: AndroidFile): string | null {
  const dir = serverEnv().ANDROID_DOWNLOADS_DIR;
  return dir ? path.join(dir, file) : null;
}

/** The release on offer, or null when there is none (downloads off, nothing published yet, or a broken file). */
export async function getAndroidRelease(): Promise<AndroidRelease | null> {
  const manifest = androidFilePath("android.json");
  const apk = androidFilePath("sealease.apk");
  if (!manifest || !apk) return null;
  try {
    const [text, file] = await Promise.all([readFile(manifest, "utf8"), stat(apk)]);
    const parsed = releaseSchema.safeParse(JSON.parse(text));
    if (!parsed.success) {
      console.error("android.json is not valid", z.prettifyError(parsed.error));
      return null;
    }
    // Half-way through publishing (APK not yet copied, or a different one): offer nothing rather than a wrong file.
    return file.size === parsed.data.sizeBytes ? parsed.data : null;
  } catch {
    return null;
  }
}
