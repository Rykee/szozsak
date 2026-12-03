import type { Mark } from "./game";

/**
 * Sound effects synthesized with the Web Audio API, so the game ships no audio files. Browsers allow
 * sound only after a user gesture, so the audio context starts on the first key or click. The muted
 * choice is kept in localStorage where the page may use it.
 */
const STORAGE_KEY = "szozsak.muted";
const FLIP_FREQUENCY: Record<Mark, number> = { GREEN: 784, YELLOW: 587, GREY: 330 };

let context: AudioContext | null = null;
let muted = readMuted();

function readMuted(): boolean {
  try {
    return window.localStorage.getItem(STORAGE_KEY) === "1";
  } catch {
    return false;
  }
}

export function isMuted(): boolean {
  return muted;
}

export function setMuted(value: boolean): void {
  muted = value;
  try {
    window.localStorage.setItem(STORAGE_KEY, value ? "1" : "0");
  } catch {
    // Storage can be blocked in an iframe. The choice then lasts until the page closes.
  }
}

function audio(): AudioContext | null {
  if (muted) return null;
  context ??= new AudioContext();
  if (context.state === "suspended") void context.resume();
  return context;
}

type Tone = { frequency: number; duration: number; delay?: number; type?: OscillatorType; volume?: number; slideTo?: number };

function play(tones: readonly Tone[]): void {
  const ctx = audio();
  if (ctx === null) return;
  for (const tone of tones) {
    const start = ctx.currentTime + (tone.delay ?? 0);
    const oscillator = ctx.createOscillator();
    const gain = ctx.createGain();
    oscillator.type = tone.type ?? "sine";
    oscillator.frequency.setValueAtTime(tone.frequency, start);
    if (tone.slideTo !== undefined) oscillator.frequency.exponentialRampToValueAtTime(tone.slideTo, start + tone.duration);
    gain.gain.setValueAtTime(0.0001, start);
    gain.gain.exponentialRampToValueAtTime(tone.volume ?? 0.12, start + 0.01);
    gain.gain.exponentialRampToValueAtTime(0.0001, start + tone.duration);
    oscillator.connect(gain).connect(ctx.destination);
    oscillator.start(start);
    oscillator.stop(start + tone.duration + 0.02);
  }
}

export const sound = {
  key: () => play([{ frequency: 520, duration: 0.05, type: "triangle", volume: 0.06 }]),
  backspace: () => play([{ frequency: 360, duration: 0.06, type: "triangle", volume: 0.05 }]),
  refuse: () => play([{ frequency: 150, duration: 0.18, type: "sawtooth", volume: 0.05, slideTo: 110 }]),
  /** One tone per tile, timed to each tile's flip. */
  reveal: (marks: readonly Mark[], stepSeconds: number, firstDelaySeconds: number) =>
    play(marks.map((mark, index) => ({ frequency: FLIP_FREQUENCY[mark], duration: 0.16, delay: firstDelaySeconds + index * stepSeconds, volume: 0.08 }))),
  win: () =>
    play([523, 659, 784, 1047].map((frequency, index) => ({ frequency, duration: 0.28, delay: index * 0.11, type: "triangle", volume: 0.1 }))),
  lose: () =>
    play([392, 349, 294].map((frequency, index) => ({ frequency, duration: 0.35, delay: index * 0.18, type: "triangle", volume: 0.08 }))),
};
