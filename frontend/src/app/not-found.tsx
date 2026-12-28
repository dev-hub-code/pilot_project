import type { Metadata } from "next";
import { Logo } from "@/components/brand/logo";
import { NotFoundCard } from "@/components/ui/not-found-card";

export const metadata: Metadata = { title: "Page not found" };

export default function NotFound() {
  return (
    <main className="flex flex-1 flex-col items-center justify-center gap-8 px-4 py-16">
      <Logo />
      <NotFoundCard href="/" label="Go to the home page" />
    </main>
  );
}
