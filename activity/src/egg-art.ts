/**
 * The pictures of the easter eggs (eggs.ts): drawn as inline SVG so the game ships no image files. A board
 * gets a garland above it and pictures beside it where the screen has room; the page gets a tint, and for
 * snow a layer of falling flakes.
 */
import { el } from "./dom";
import type { Egg } from "./eggs";

const RED = "#ce2939";
const WHITE = "#ffffff";
const GREEN = "#477050";

function svg(viewBox: string, body: string, className: string): HTMLElement {
  const holder = el("div", `egg-art ${className}`);
  holder.innerHTML = `<svg viewBox="${viewBox}" aria-hidden="true" focusable="false">${body}</svg>`;
  return holder;
}

/** One red pepper whose stem starts at the origin and which hangs downward, about 72 units long. */
function pepper(x: number, y: number, angle: number, scale = 1): string {
  return `<g transform="translate(${x} ${y}) rotate(${angle}) scale(${scale})">
    <path d="M0 0 q3 -6 7 -8" stroke="#3b6b2a" stroke-width="3" fill="none" stroke-linecap="round"/>
    <path d="M-9 8 q9 -6 18 0 c4 16 1 38 -6 56 c-2 5 -4 8 -5 8 c-1 -6 -3 -16 -6 -28 c-4 -14 -4 -26 -1 -36z" fill="#c62828"/>
    <path d="M-4 14 c-2 12 -1 26 2 38" stroke="#ef6b5b" stroke-width="2.5" fill="none" stroke-linecap="round" opacity="0.8"/>
    <path d="M-9 8 q9 -9 18 0 q-9 5 -18 0z" fill="#2e7d32"/>
  </g>`;
}

/** A string of dried peppers hanging from a nail: a paprikafüzér. */
function garland(): HTMLElement {
  const peppers = Array.from({ length: 7 }, (_, index) => {
    const side = index % 2 === 0 ? -1 : 1;
    return pepper(50 + side * 3, 14 + index * 54, side * 24);
  }).join("");
  return svg(
    "0 0 100 440",
    `<circle cx="50" cy="5" r="4" fill="#8d8d8d"/>
     <path d="M50 6 C46 120 54 240 49 420" stroke="#c9b48a" stroke-width="2.5" fill="none"/>${peppers}`,
    "egg-art--garland",
  );
}

/** A ring of sausage, its two ends tied with twine at the bottom, with flecks of fat: a kolbászkarika. */
function kolbasz(): HTMLElement {
  const flecks = Array.from({ length: 16 }, (_, index) => {
    const angle = ((130 + index * 18) * Math.PI) / 180;
    const radius = 32 + (index % 3) * 3 - 3;
    return `<circle cx="${(60 + Math.cos(angle) * radius).toFixed(1)}" cy="${(52 + Math.sin(angle) * radius).toFixed(1)}" r="1.6" fill="#f3d3b5" opacity="0.85"/>`;
  }).join("");
  return svg(
    "0 0 120 110",
    `<path d="M46 81 A32 32 0 1 1 74 81" stroke="#6e2014" stroke-width="20" fill="none" stroke-linecap="round"/>
     <path d="M41 70 A28 28 0 1 1 79 70" stroke="#a63a24" stroke-width="5" fill="none" stroke-linecap="round" opacity="0.6" transform="translate(0 -3)"/>
     ${flecks}
     <path d="M46 88 q7 10 14 2 q7 8 14 -2 M60 90 l-3 12 M60 90 l4 11" stroke="#e8d9b0" stroke-width="2.2" fill="none" stroke-linecap="round"/>`,
    "egg-art--kolbasz",
  );
}

/** A tricolor rosette with two ribbon tails: a kokárda. */
function kokarda(): HTMLElement {
  const tail = (angle: number) => `<g transform="rotate(${angle} 50 52)">
      <rect x="44" y="52" width="4" height="62" fill="${RED}"/><rect x="48" y="52" width="4" height="62" fill="${WHITE}"/>
      <rect x="52" y="52" width="4" height="62" fill="${GREEN}"/></g>`;
  const pleats = Array.from({ length: 24 }, (_, index) => {
    const a = (index / 24) * Math.PI * 2;
    const line = (r: number) => `${(50 + Math.cos(a) * r).toFixed(1)} ${(50 + Math.sin(a) * r).toFixed(1)}`;
    return `<path d="M${line(16)} L${line(40)}" stroke="#000" stroke-opacity="0.14" stroke-width="1"/>`;
  }).join("");
  return svg(
    "0 0 100 130",
    `${tail(-20)}${tail(20)}
     <circle cx="50" cy="50" r="40" fill="${RED}"/><circle cx="50" cy="50" r="27" fill="${WHITE}"/>
     <circle cx="50" cy="50" r="15" fill="${GREEN}"/>${pleats}<circle cx="50" cy="50" r="5" fill="#365a3e"/>`,
    "egg-art--kokarda",
  );
}

/** A kettle of goulash on a tripod over a fire, steaming. */
function bogracs(): HTMLElement {
  const steam = [38, 50, 62]
    .map((x, index) => `<path class="egg-steam" style="--i:${index}" d="M${x} 58 c-6 -8 6 -14 0 -22 c-6 -8 6 -14 0 -22" stroke="#e8eef0" stroke-width="3" fill="none" stroke-linecap="round"/>`)
    .join("");
  return svg(
    "0 0 100 160",
    `${steam}
     <path d="M50 4 L14 156 M50 4 L86 156 M50 4 L50 150" stroke="#6d4c33" stroke-width="4" stroke-linecap="round"/>
     <path d="M50 4 L50 62" stroke="#9e9e9e" stroke-width="2"/>
     <path d="M30 66 Q50 54 70 66" stroke="#9e9e9e" stroke-width="2" fill="none"/>
     <path d="M24 70 h52 c0 26 -10 40 -26 40 c-16 0 -26 -14 -26 -40z" fill="#262626"/>
     <ellipse cx="50" cy="70" rx="26" ry="5" fill="#b33a1d"/>
     <path class="egg-flame" d="M36 150 c-2 -14 8 -16 6 -28 c8 8 12 14 10 22 c4 -6 2 -12 6 -16 c6 10 6 18 2 24z" fill="#ff9800"/>
     <path class="egg-flame egg-flame--inner" d="M44 150 c-1 -8 5 -10 4 -18 c5 6 8 10 6 16 c2 -2 2 -6 4 -8 c3 6 2 10 -1 12z" fill="#ffeb3b"/>
     <path d="M26 152 l48 -4 M30 146 l40 8" stroke="#5d4037" stroke-width="5" stroke-linecap="round"/>`,
    "egg-art--bogracs",
  );
}

/** A snowman in a hat. */
function snowman(): HTMLElement {
  return svg(
    "0 0 100 150",
    `<circle cx="50" cy="112" r="34" fill="#f4f8fb"/><circle cx="50" cy="58" r="24" fill="#f4f8fb"/>
     <rect x="32" y="32" width="36" height="6" rx="2" fill="#333" stroke="#666"/><rect x="38" y="10" width="24" height="24" fill="#333" stroke="#666"/>
     <rect x="38" y="27" width="24" height="4" fill="${RED}"/>
     <circle cx="42" cy="52" r="2.5" fill="#222"/><circle cx="58" cy="52" r="2.5" fill="#222"/>
     <path d="M50 58 l14 4 l-14 3z" fill="#f57c00"/>
     <circle cx="50" cy="98" r="3" fill="#222"/><circle cx="50" cy="112" r="3" fill="#222"/><circle cx="50" cy="126" r="3" fill="#222"/>`,
    "egg-art--snowman",
  );
}

/** A rope across the top of the board with small peppers and a rosette in the middle. */
function topGarland(): HTMLElement {
  const sag = (t: number) => 4 * (1 - t) * (1 - t) + 2 * (1 - t) * t * 30 + 4 * t * t;
  const peppers = [0.08, 0.2, 0.32, 0.68, 0.8, 0.92]
    .map((t, index) => pepper(320 * t, sag(t), index % 2 === 0 ? -14 : 14, 0.38))
    .join("");
  const t = 0.5;
  return svg(
    "0 0 320 48",
    `<path d="M0 4 Q160 30 320 4" stroke="#c9b48a" stroke-width="1.5" fill="none"/>${peppers}
     <g transform="translate(160 ${sag(t) - 2}) scale(0.16) translate(-50 -50)">
       <circle cx="50" cy="50" r="40" fill="${RED}"/><circle cx="50" cy="50" r="27" fill="${WHITE}"/><circle cx="50" cy="50" r="15" fill="${GREEN}"/>
     </g>`,
    "egg-art--top",
  );
}

function side(where: "left" | "right", ...art: HTMLElement[]): HTMLElement {
  const panel = el("div", `egg-side egg-side--${where}`);
  panel.append(...art);
  return panel;
}

/** The decoration around a board for the egg, laid over the board's own box (see .egg-decor). */
export function renderEggDecor(egg: Egg): HTMLElement {
  const decor = el("div", `egg-decor egg-decor--${egg}`);
  decor.setAttribute("aria-hidden", "true");
  switch (egg) {
    case "magyar":
      decor.append(topGarland(), side("left", kokarda(), garland(), kolbasz()), side("right", kokarda(), garland(), kolbasz()));
      break;
    case "gulyas":
      decor.append(side("left", bogracs()), side("right", garland()));
      break;
    case "havas":
      decor.append(side("left", snowman()), side("right", snowman()));
      break;
    default: {
      const _exhaustive: never = egg;
      return _exhaustive;
    }
  }
  return decor;
}

const FLAKES = 40;

function snowfall(): HTMLElement {
  const layer = el("div", "snowfall");
  layer.setAttribute("aria-hidden", "true");
  for (let index = 0; index < FLAKES; index++) {
    // Spread by the golden ratio, so the flakes look scattered but stay the same from one visit to the next.
    const spread = (index * 0.618034) % 1;
    const flake = el("span", "flake", "❄");
    flake.style.setProperty("--x", `${(spread * 100).toFixed(1)}%`);
    flake.style.setProperty("--size", `${(0.6 + ((index * 7) % 10) / 10).toFixed(2)}rem`);
    flake.style.setProperty("--fall", `${(7 + ((index * 3) % 8)).toFixed(0)}s`);
    flake.style.setProperty("--delay", `${(-((index * 1.37) % 10)).toFixed(2)}s`);
    layer.append(flake);
  }
  return layer;
}

let pageLayer: HTMLElement | null = null;

/** Tints the page for the egg, or takes the tint off with null. Snow also falls over the page. */
export function showPageEgg(egg: Egg | null): void {
  if (egg === null) delete document.body.dataset.egg;
  else document.body.dataset.egg = egg;
  pageLayer?.remove();
  pageLayer = egg === "havas" ? snowfall() : null;
  if (pageLayer !== null) document.body.append(pageLayer);
}
