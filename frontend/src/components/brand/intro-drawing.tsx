import type { ReactNode } from "react";
import { BlockOutlines, Cables, Clouds, GLITTER, Sea, Vessel, Wake } from "@/components/brand/intro-scene";
import { LogoMarkShapes } from "@/components/brand/logo";

/**
 * Places the vessel with the mark amidships (together x -46–90, y -8–56, in the mark's coordinates) in the middle of
 * the 100 × 100 view box. The .intro-zoom origin in globals.css is the centre of the middle block's front face under
 * this transform, (47.5, 49.25): change the two together.
 */
const CENTRED = "translate(39 37) scale(0.5)";

/**
 * One sheet of the drawing. Each moving part has its own, so the browser slides finished pictures instead of redrawing
 * the scene every frame. "slice" makes the view box cover the screen: one of its units is 1vmax.
 */
function Sheet({ className = "", children }: { className?: string; children: ReactNode }) {
  return (
    <svg viewBox="0 0 100 100" preserveAspectRatio="xMidYMid slice" focusable="false"
      className={`absolute inset-0 size-full overflow-visible ${className}`}>
      {children}
    </svg>
  );
}

/**
 * The logo intro as an illustration, where the 3D film (film/film.ts) would not run well: at golden hour a container
 * vessel comes in, and a crane lowers the logo's three blocks into the middle of its cargo. The finished logo opens into
 * a cutout the colour of the page, which grows until it fills the screen. The motion is CSS (globals.css, "Logo intro").
 */
export default function IntroDrawing() {
  return (
    <>
      <Sheet className="intro-clouds"><Clouds /></Sheet>
      <div className="intro-zoom absolute inset-0">
        <Sheet className="intro-sail"><g transform={CENTRED}><Vessel /></g></Sheet>
        {/* The cutout, in the colour of the page; hidden until the blocks that cover it have landed. */}
        <Sheet className="intro-cutout">
          <g transform={CENTRED}>
            <BlockOutlines />
            <LogoMarkShapes ink="var(--background)" gold="var(--background)" />
          </g>
        </Sheet>
        <Sheet className="intro-blocks">
          <g transform={CENTRED}>
            <g className="intro-hoist"><Cables /></g>
            <g className="intro-load"><BlockOutlines /></g>
            <g className="intro-load"><LogoMarkShapes ink="var(--on-ink)" gold="var(--gold-on-ink)" /></g>
            {/* A glint of sun crosses the blocks just before they open. */}
            <clipPath id="intro-mark"><path d="M2 29H5V20.5H8V12L13.5 8.5H37.5V16.5L34.5 18.5V25L31.5 27V33.5L26 37H2z" /></clipPath>
            <g clipPath="url(#intro-mark)">
              <path className="intro-glint" fill="var(--sun)" fillOpacity="0.85" d="M-16 40L2 4H8L-10 40zM-7 40L11 4H13L-5 40z" />
            </g>
          </g>
        </Sheet>
        <Sheet className="intro-sea"><g transform={CENTRED}><Sea /></g></Sheet>
        <Sheet className="intro-sail"><g transform={CENTRED}><Wake /></g></Sheet>
        <Sheet className="intro-glitter">
          <path transform={CENTRED} stroke="var(--sun)" strokeWidth="0.55" strokeLinecap="round" d={GLITTER} />
        </Sheet>
      </div>
    </>
  );
}
