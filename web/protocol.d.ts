export type Pair = [number, number];
export type Load = [joint: number, x: number, y: number];
export type Frame = [iteration: number, weight: number, objective: number, residual: number, done: boolean, forces: Pair[]];
export type Reference = [joints: Pair[], members: Pair[], loads: Load[]];
export type Parameters = { preset: string; rate: number };
export type Request =
  | { type: "reset"; id: number; parameters: Parameters }
  | { type: "advance"; id: number; steps: number };
export type Reply =
  | { type: "ready" | "fatal" }
  | { type: "reset"; id: number; frame: Frame; reference: Reference }
  | { type: "advance"; id: number; frame: Frame }
  | { type: "failed"; id: number; message: string };
export interface Proxy<T> {
  toJs(options: { create_pyproxies: false }): T;
  destroy(): void;
}
export interface SimulationProxy {
  advance(steps: number): void;
  frame(): Proxy<Frame>;
  reference(): Proxy<Reference>;
  destroy(): void;
}
export interface WorkerScope {
  importScripts(url: string): void;
  location: Location;
  loadPyodide(options: { indexURL: string }): Promise<{
    FS: { mkdir(path: string): void; writeFile(path: string, contents: string): void };
    runPython(code: string): (parameters: string, data: string) => SimulationProxy;
  }>;
  onmessage: (event: MessageEvent<Request>) => void;
  postMessage(message: Reply): void;
}
