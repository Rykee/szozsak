/** A few seconds of fireworks on a canvas over the page, in the game's and the flag's colors. */
const COLORS = ["#3c9f6a", "#d6a23a", "#ce2939", "#ffffff", "#477050"];
const DURATION_MS = 3200;
const GRAVITY = 0.045;

type Spark = { x: number; y: number; vx: number; vy: number; life: number; color: string };

export function launchFireworks(): void {
  if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  const canvas = document.createElement("canvas");
  canvas.className = "fireworks";
  const context = canvas.getContext("2d");
  if (context === null) return;
  const scale = window.devicePixelRatio || 1;
  canvas.width = window.innerWidth * scale;
  canvas.height = window.innerHeight * scale;
  context.scale(scale, scale);
  document.body.append(canvas);

  const sparks: Spark[] = [];
  const start = performance.now();
  let nextBurst = start;

  function burst(): void {
    const x = window.innerWidth * (0.15 + Math.random() * 0.7);
    const y = window.innerHeight * (0.12 + Math.random() * 0.35);
    const color = COLORS[Math.floor(Math.random() * COLORS.length)] ?? "#ffffff";
    for (let i = 0; i < 72; i++) {
      const angle = (Math.PI * 2 * i) / 72;
      const speed = 1.8 + Math.random() * 2.8;
      sparks.push({ x, y, vx: Math.cos(angle) * speed, vy: Math.sin(angle) * speed, life: 1, color });
    }
  }

  function frame(now: number): void {
    if (context === null) return;
    if (now - start < DURATION_MS - 900 && now >= nextBurst) {
      burst();
      nextBurst = now + 280 + Math.random() * 320;
    }
    context.clearRect(0, 0, window.innerWidth, window.innerHeight);
    for (const spark of sparks) {
      spark.x += spark.vx;
      spark.y += spark.vy;
      spark.vy += GRAVITY;
      spark.vx *= 0.985;
      spark.life -= 0.012;
      if (spark.life <= 0) continue;
      context.globalAlpha = spark.life;
      context.fillStyle = spark.color;
      context.beginPath();
      context.arc(spark.x, spark.y, 3, 0, Math.PI * 2);
      context.fill();
    }
    if (now - start < DURATION_MS) {
      requestAnimationFrame(frame);
    } else {
      canvas.remove();
    }
  }
  requestAnimationFrame(frame);
}
