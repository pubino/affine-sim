/**
 * @template {Element} T
 * @param {string} id
 * @param {{new(): T}} constructor
 */
function find(id, constructor) {
  const node = document.getElementById(id);
  if (!(node instanceof constructor)) throw new Error(`Missing element ${id}`);
  return node;
}

const preset = find("preset", HTMLSelectElement);
const rate = find("rate", HTMLInputElement);
const strength = find("strength", HTMLInputElement);
const canvas = find("plot", HTMLCanvasElement);
const details = find("force-details", HTMLDetailsElement);
const table = find("forces", HTMLTableSectionElement);
/** @type {import("./protocol").Reference | null} */
let geometry = null;
/** @type {import("./protocol").Frame | null} */
let latest = null;

export const stepsPerFrame = 1;

/** @param {import("./protocol").Frame} frame */
export function isDone(frame) {
  return frame[4];
}

export function getParameters() {
  return { preset: preset.value, rate: rate.valueAsNumber };
}

/** @param {CanvasRenderingContext2D} painter @param {import("./protocol").Reference} reference
 * @param {import("./protocol").Pair[]} forces @param {number} widthScale
 */
function draw(painter, [joints, members, loads], forces, widthScale) {
  const w = canvas.width;
  const h = canvas.height;
  const x = joints.map(([a]) => a);
  const y = joints.map(([, b]) => b);
  const spanX = Math.max(...x) - Math.min(...x);
  const spanY = Math.max(...y) - Math.min(...y);
  const midX = (Math.max(...x) + Math.min(...x)) / 2;
  const midY = (Math.max(...y) + Math.min(...y)) / 2;
  const scale = Math.min((w - 90) / Math.max(1, spanX), (h - 90) / Math.max(1, spanY));
  const display = joints.map(([a, b]) => [w / 2 + (a - midX) * scale, h / 2 - (b - midY) * scale]);
  const maxForce = Math.max(...forces.map(([p, n]) => Math.abs(p - n)));
  const normal = Math.sqrt(maxForce || Math.max(...forces.map(([p, n]) => p + n)));
  painter.fillStyle = "#f5f8fb";
  painter.fillRect(0, 0, w, h);
  painter.lineCap = "round";
  members.forEach(([a, b], index) => {
    const [tension, compression] = forces[index];
    if (tension + compression <= 0.001) return;
    const net = tension - compression;
    painter.strokeStyle = net > 0.00001 ? "#256997" : net < -0.00001 ? "#aa4537" : "#91a6b7";
    painter.lineWidth = Math.min(25, Math.max(1.2, 2 * scale * Math.sqrt(tension + compression) / (widthScale * normal)));
    painter.beginPath();
    painter.moveTo(.../** @type {import("./protocol").Pair} */ (display[a]));
    painter.lineTo(.../** @type {import("./protocol").Pair} */ (display[b]));
    painter.stroke();
  });

  const loaded = new Set(loads.filter(([, fx, fy]) => fx || fy).map(([joint]) => joint));
  display.forEach(([a, b], index) => {
    painter.beginPath();
    painter.arc(a, b, loaded.has(index) || index < 2 ? 6.5 : 2.4, 0, 2 * Math.PI);
    painter.fillStyle = loaded.has(index) ? "#9b670b" : index < 2 ? "#58446c" : "#637b8e";
    painter.fill();
  });
  painter.strokeStyle = "#9b670b";
  painter.lineWidth = 2.5;
  loads.forEach(([joint, fx, fy]) => {
    const length = Math.hypot(fx, fy);
    if (!length) return;
    const dx = fx / length;
    const dy = -fy / length;
    const [x, y] = display[joint];
    const endX = x - 8 * dx;
    const endY = y - 8 * dy;
    painter.beginPath();
    painter.moveTo(endX - 24 * dx, endY - 24 * dy);
    painter.lineTo(endX, endY);
    painter.moveTo(endX - 7 * dx + 4 * dy, endY - 7 * dy - 4 * dx);
    painter.lineTo(endX, endY);
    painter.lineTo(endX - 7 * dx - 4 * dy, endY - 7 * dy + 4 * dx);
    painter.stroke();
  });
}

function updateTable() {
  if (!details.open || !latest || !geometry) return;
  const forces = latest[5];
  table.replaceChildren();
  geometry[1].forEach(([a, b], index) => {
    const row = table.insertRow();
    row.insertCell().textContent = `${a}–${b}`;
    row.insertCell().textContent = (forces[index][0] - forces[index][1]).toFixed(6);
  });
}

/** @param {import("./protocol").Frame} frame @param {import("./protocol").Reference | null} reference */
export function render(frame, reference) {
  if (!reference) return;
  const [step, weight, objective, residual, , forces] = frame;
  const painter = canvas.getContext("2d");
  if (!painter) throw new Error("Canvas is unavailable.");
  const widthScale = strength.validity.valid && strength.value ? strength.valueAsNumber : 10;
  draw(painter, reference, forces, widthScale);
  find("iteration", HTMLElement).textContent = String(step);
  find("weight", HTMLElement).textContent = weight.toFixed(5);
  find("objective", HTMLElement).textContent = objective.toFixed(5);
  find("residual", HTMLElement).textContent = residual.toExponential(2);
  geometry = reference;
  latest = frame;
  updateTable();
}

details.addEventListener("toggle", updateTable);
