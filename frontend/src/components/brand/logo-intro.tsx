"use client";

import { usePathname } from "next/navigation";
import { lazy, Suspense, useEffect, useRef, useState } from "react";
import type { Film } from "@/components/brand/film/film";

const IntroDrawing = lazy(() => import("@/components/brand/intro-drawing"));

/** waiting: the bare sky, until the film has loaded. film or drawing: playing. open: the page is fading in. */
type Stage = "waiting" | "film" | "drawing" | "open" | "gone";

/** A colour token (globals.css) as three numbers from 0 to 1: the browser turns any CSS colour into pixels. */
function token(element: Element, name: string): [number, number, number] {
  const pen = document.createElement("canvas").getContext("2d", { willReadFrequently: true })!;
  pen.fillStyle = getComputedStyle(element).getPropertyValue(name);
  pen.fillRect(0, 0, 1, 1);
  const [r = 255, g = 255, b = 255] = pen.getImageData(0, 0, 1, 1).data;
  return [r / 255, g / 255, b / 255];
}

/**
 * The preloader, on every full load of the home page: a short 3D film of a ship's stacks of containers pressed into the logo, which
 * ends going through the logo into the page (film/film.ts). Devices that cannot play it well get an illustration of the
 * same story. A click or a key skips it. The sky is there from the first paint; if scripts are late or never run, CSS
 * uncovers the page by itself (globals.css, "Logo intro"). Moving to the home page from another does not play
 * it: it sits in the root layout, which stays in place, and only looks at the page that was loaded.
 */
export function LogoIntro() {
  const pathname = usePathname();
  const [stage, setStage] = useState<Stage>(pathname === "/" ? "waiting" : "gone");
  const root = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  const film = useRef<Film | null>(null);

  useEffect(() => {
    const element = root.current;
    // Hidden: reduced motion, or CSS has uncovered the page already.
    if (!element || !canvas.current || getComputedStyle(element).display === "none") return;
    let over = false;
    const late = () => getComputedStyle(element).opacity !== "1";
    const open = () => setStage((now) => (now === "gone" ? now : "open"));

    import("@/components/brand/film/film").then(({ playFilm }) => {
      if (over || !canvas.current || late()) return;
      film.current = playFilm(canvas.current, {
        night: getComputedStyle(element).colorScheme === "dark" || (getComputedStyle(element).colorScheme !== "light" && matchMedia("(prefers-color-scheme: dark)").matches),
        page: token(element, "--background"),
        logo: [token(element, "--on-ink"), token(element, "--gold")],
        font: getComputedStyle(element).fontFamily,
        onReady: () => setStage((now) => (now === "waiting" && !late() ? "film" : now)),
        onOpen: open,
      });
      if (!film.current) setStage((now) => (now === "waiting" ? "drawing" : now));
    }).catch(() => { /* CSS uncovers the page. */ });

    addEventListener("pointerdown", open);
    addEventListener("keydown", open);
    return () => {
      over = true;
      film.current?.stop();
      removeEventListener("pointerdown", open);
      removeEventListener("keydown", open);
    };
  }, []);

  // Nothing is left running, or in the graphics memory, behind the page.
  useEffect(() => {
    if (stage === "gone") film.current?.stop();
  }, [stage]);

  if (stage === "gone") return null;
  return (
    <div ref={root} aria-hidden="true" data-stage={stage} className="intro fixed inset-0 z-[100] overflow-hidden"
      onAnimationEnd={(event) => { if (event.target === event.currentTarget) setStage("gone"); }}>
      {stage === "drawing" ? <Suspense><IntroDrawing /></Suspense> : <canvas ref={canvas} className="intro-film absolute inset-0 size-full" />}
    </div>
  );
}
