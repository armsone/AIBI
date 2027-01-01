const assert = require("assert");
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const source = fs.readFileSync(
  path.join(__dirname, "..", "packages", "runtime", "aibi-gate.js"),
  "utf8"
);
const context = vm.createContext({});
vm.runInContext(source, context, { filename: "aibi-gate.js" });
const aibiGate = context.aibiGate;

let passed = 0;

assert.strictEqual(typeof aibiGate, "function", "aibiGate should be a function");
passed += 1;

function check(name, state, expected) {
  assert.strictEqual(aibiGate(state), expected, name);
  passed += 1;
}

check("normal send", { phase: "send", ready: true }, "send");
check("normal result", { phase: "result", fresh: true, stable: true }, "accept");

check(
  "duplicate send is blocked by attempted",
  { phase: "send", ready: true, attempted: true },
  "wait"
);
check(
  "duplicate stream is blocked by generating",
  { phase: "send", ready: true, generating: true },
  "wait"
);
check(
  "duplicate result is blocked by generating",
  { phase: "result", fresh: true, stable: true, generating: true },
  "wait"
);
check(
  "duplicate result is blocked by applied",
  { phase: "result", fresh: true, stable: true, applied: true },
  "wait"
);

check(
  "stale state blocks",
  { phase: "send", ready: true, stale: true },
  "block"
);
check(
  "cancelled state blocks",
  { phase: "send", ready: true, cancelled: true },
  "block"
);
check(
  "delayed send waits",
  { phase: "send", ready: false },
  "wait"
);
check(
  "delayed result waits when not fresh",
  { phase: "result", fresh: false, stable: true },
  "wait"
);
check(
  "delayed result waits when not stable",
  { phase: "result", fresh: true, stable: false },
  "wait"
);

check(
  "missing attachments waits",
  { phase: "send", ready: true, attachmentsReady: false },
  "wait"
);
check(
  "ready attachments do not block",
  { phase: "send", ready: true, attachmentsReady: true },
  "send"
);

check(
  "challenge blocks",
  { phase: "send", ready: true, challenge: true },
  "block"
);
check(
  "login requirement blocks",
  { phase: "send", ready: true, loginRequired: true },
  "block"
);
check(
  "auth error blocks",
  { phase: "send", ready: true, loginRequired: true, error: true },
  "block"
);

check(
  "ambiguous state waits",
  { phase: "send", ready: true, ambiguous: true },
  "wait"
);
check(
  "ambiguous result waits",
  { phase: "result", fresh: true, stable: true, ambiguous: true },
  "wait"
);

check(
  "streaming send waits",
  { phase: "send", ready: true, generating: true },
  "wait"
);
check(
  "error blocks send",
  { phase: "send", ready: true, error: true },
  "block"
);
check(
  "error blocks result",
  { phase: "result", fresh: true, stable: true, error: true },
  "block"
);

check("result attachments missing waits", { phase: "result", fresh: true, stable: true, attachmentsReady: false }, "wait");
check("stale result blocks", { phase: "result", fresh: true, stable: true, stale: true }, "block");
check("unknown phase blocks", { phase: "draft" }, "block");
check("missing phase blocks", {}, "block");
check("null phase blocks", { phase: null }, "block");

console.log("gate tests passed: " + passed + " assertions");
