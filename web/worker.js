const scope = /** @type {import("./protocol").WorkerScope} */ (/** @type {unknown} */ (self));

/** @param {string} file */
async function read(file) {
  const response = await fetch(new URL(file, scope.location.href));
  if (!response.ok) throw new Error(`Could not load ${file}.`);
  return response.text();
}

async function initialize() {
  const vendor = new URL("./vendor/", scope.location.href).href;
  scope.importScripts(new URL("pyodide.js", vendor).href);
  const names = ["house", "struct1", "struct6", "struct6a", "struct8", "bridge", "bridge2", "bridge3"];
  const [python, source, factor, entries] = await Promise.all([
    scope.loadPyodide({ indexURL: vendor }),
    read("simulation.py"),
    read("factor.py"),
    Promise.all(names.map(async (name) => /** @type {[string, string]} */ (
      [name, await read(`structures/${name}.data`)]
    ))),
  ]);
  python.FS.mkdir("/home/pyodide/web");
  python.FS.writeFile("/home/pyodide/web/simulation.py", source);
  python.FS.writeFile("/home/pyodide/web/factor.py", factor);
  return {
    create: python.runPython("from web.simulation import create\ncreate"),
    structures: new Map(entries),
  };
}

/** @template T @param {import("./protocol").Proxy<T>} proxy */
function convert(proxy) {
  try {
    return proxy.toJs({ create_pyproxies: false });
  } finally {
    proxy.destroy();
  }
}

initialize().then(({ create, structures }) => {
  /** @type {import("./protocol").SimulationProxy | undefined} */
  let simulation;
  scope.onmessage = ({ data }) => {
    try {
      if (data.type === "reset") {
        const file = structures.get(data.parameters.preset);
        if (file === undefined) throw new Error("Unknown structure.");
        const next = create(JSON.stringify(data.parameters.rate), file);
        simulation?.destroy();
        simulation = next;
        scope.postMessage({
          type: "reset", id: data.id,
          frame: convert(simulation.frame()),
          reference: convert(simulation.reference()),
        });
        return;
      }
      if (!simulation) throw new Error("The simulation must be initialized.");
      simulation.advance(data.steps);
      scope.postMessage({ type: "advance", id: data.id, frame: convert(simulation.frame()) });
    } catch (error) {
      const message = String(error).match(/ValueError: ([^\r\n]+)/)?.[1];
      scope.postMessage({ type: "failed", id: data.id, message: message ?? "The solver stopped unexpectedly." });
    }
  };
  scope.postMessage({ type: "ready" });
}, () => scope.postMessage({ type: "fatal" }));
