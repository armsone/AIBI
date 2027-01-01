'use strict';

// Shared AIBI gate integration check. Synthetic state only: no live site, prompt, answer or session data.
//   node tests/gate-integration.test.js                  all 5 integration paths
//   node tests/gate-integration.test.js --portable       AIBI portable runtime only
//   node tests/gate-integration.test.js --installed-mac  all 5 paths plus the installed HanTool.app resources
// Scope and limits: docs/provider-change-playbook.md

const assert = require('assert');
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const root = path.resolve(__dirname, '..');
const BEGIN = '// AIBI_GATE_BEGIN';
const END = '// AIBI_GATE_END';
const CALL = /\baibiGate\s*\(/;
const PORTABLE = 'packages/runtime/aibi-browser-runtime.js';
const HANTOOL_RESOURCES = '../HanTool/Resources';
const HANTOOL_RUNTIME = `${HANTOOL_RESOURCES}/aibi-browser-runtime.js`;
const INSTALLED_RESOURCES = '/Applications/HanTool.app/Contents/Resources';
const STARGRAM_TEST = '../Stargram/StargramQA/Tests/StargramQATests.swift';
// Every integration must make both the send and the result decision in production code.
const TARGETS = [
  PORTABLE,
  HANTOOL_RUNTIME,
  '../HanTool/BrowserModule/Sources/AssistantWebSession.swift',
  '../Stargram/iManagerAI/Features/Composer/ExternalAIBrowserView.swift',
  '../Stargram-Android/app/src/main/java/com/armsone/imanagerai/ui/externalai/ExternalAIScripts.kt',
];

// Which final-send inputs each runtime reads itself. The HanTool runtime does not re-read login,
// challenge or a staged image batch there, and this test does not cover its native host.
const PORTABLE_CHECKS = { finalSendAuth: true, stagedBatch: true };
const HANTOOL_CHECKS = { finalSendAuth: false, stagedBatch: false };

const args = process.argv.slice(2);
assert.ok(args.every(arg => arg === '--portable' || arg === '--installed-mac'), 'supported: --portable, --installed-mac');
const portableOnly = args.includes('--portable');
const installedMac = args.includes('--installed-mac');
assert.ok(!(portableOnly && installedMac), '--portable cannot be combined with --installed-mac');
const targets = portableOnly ? [PORTABLE] : TARGETS;

const read = file => fs.readFileSync(path.resolve(root, file), 'utf8');
const withoutComments = source => source.split('\n').filter(line => !/^\s*(\/\/|\/\*|\*)/.test(line)).join('\n');
const countCalls = source => (source.match(new RegExp(CALL.source, 'g')) || []).length;

// Line endings, trailing space and the common host-literal indentation are not source differences.
function normalize(source) {
  const lines = source.replace(/\r\n?/g, '\n').split('\n').map(line => line.replace(/\s+$/, ''));
  while (lines.length && !lines[0]) lines.shift();
  while (lines.length && !lines[lines.length - 1]) lines.pop();
  const indent = Math.min(...lines.filter(Boolean).map(line => line.match(/^[ \t]*/)[0].length));
  return lines.map(line => line.slice(indent)).join('\n');
}

const canonical = normalize(read('packages/runtime/aibi-gate.js'));

function extract(source) {
  const lines = source.replace(/\r\n?/g, '\n').split('\n');
  const find = marker => lines.reduce((hits, line, index) => (line.trim() === marker ? hits.concat(index) : hits), []);
  const begin = find(BEGIN);
  const end = find(END);
  assert.ok(begin.length === 1 && end.length === 1 && begin[0] < end[0], 'expected one standalone BEGIN/END marker pair');
  return {
    block: lines.slice(begin[0] + 1, end[0]).join('\n'),
    outside: withoutComments(lines.slice(0, begin[0]).concat(lines.slice(end[0] + 1)).join('\n')),
  };
}

// Each step is [state, expected decision].
const send = extra => Object.assign({ phase: 'send', ready: true }, extra);
const result = extra => Object.assign({ phase: 'result', fresh: true, stable: true }, extra);
const SEQUENCES = {
  normal: [[send(), 'send'], [result(), 'accept']],
  duplicate: [[send(), 'send'], [send({ attempted: true }), 'wait'], [result(), 'accept'], [result({ applied: true }), 'wait']],
  delayed: [[send({ ready: false }), 'wait'], [send(), 'send'], [result({ fresh: false }), 'wait'], [result(), 'accept']],
  priorTask: [[send({ stale: true }), 'block'], [result({ stale: true }), 'block']],
  cancel: [[send({ cancelled: true }), 'block'], [result({ cancelled: true }), 'block']],
  auth: [[send({ loginRequired: true }), 'block'], [send({ challenge: true }), 'block'], [result({ loginRequired: true }), 'block']],
  partialAttachment: [[send({ attachmentsReady: false }), 'wait'], [send({ attachmentsReady: true }), 'send']],
  streamingReplacement: [
    [result({ generating: true, stable: false }), 'wait'],
    [result({ stable: false }), 'wait'],
    [result({ generating: true }), 'wait'],
    [result(), 'accept'],
  ],
  error: [[send({ error: true }), 'block'], [result({ error: true }), 'block']],
};

// The marked copy must be the shared source, defined once, and make the shared decisions.
function checkGateBlock(source, label) {
  const extracted = extract(source);
  assert.ok(normalize(extracted.block) === canonical, 'marked block differs from packages/runtime/aibi-gate.js');
  assert.strictEqual((source.match(/function\s+aibiGate\s*\(/g) || []).length, 1, 'aibiGate must be defined exactly once');

  const context = vm.createContext({});
  vm.runInContext(extracted.block, context, { filename: `${label}#aibiGate` });
  assert.strictEqual(typeof context.aibiGate, 'function', 'marked block must define aibiGate');
  for (const [name, steps] of Object.entries(SEQUENCES)) {
    steps.forEach(([state, expected], index) => {
      assert.strictEqual(context.aibiGate(state), expected, `${name} step ${index}`);
    });
  }
  return extracted;
}

// Swift and Kotlin hosts keep the gate in a string constant. A call only resolves in the page if the
// same script string interpolates that constant before it. This reads source text; it does not compile.
function checkEmbedding(source, outside, kotlin) {
  const literals = Array.from(source.matchAll(/(#*)"""([\s\S]*?)"""\1/g),
    match => ({ start: match.index, hashes: match[1], body: match[2] }));
  const owner = literals.find(literal => literal.body.split('\n').some(line => line.trim() === BEGIN));
  assert.ok(owner, 'marked block is not inside a multiline string');
  const declared = source.slice(0, owner.start).match(/\b(?:let|val)\s+(\w+)\s*=\s*$/);
  assert.ok(declared, 'gate string has no constant name');
  const name = declared[1];

  let embedded = 0;
  for (const literal of literals) {
    if (literal === owner) continue;
    const code = withoutComments(literal.body);
    const call = code.search(CALL);
    if (call < 0) continue;
    // Kotlin: $name or ${name}. Swift: \(name), or \#(name) inside a #"""raw""" string.
    const interpolation = kotlin
      ? new RegExp(`\\$(?:\\{${name}\\}|${name}(?!\\w))`)
      : new RegExp(`(?<!\\\\)\\\\${literal.hashes}\\(${name}\\)`);
    const at = code.search(interpolation);
    assert.ok(at >= 0 && at < call, `a script calls aibiGate without interpolating ${name} first`);
    embedded += countCalls(code);
  }
  assert.strictEqual(embedded, countCalls(outside), 'aibiGate call outside an embedded script string');
}

function checkTarget(target) {
  const source = read(target);
  const { outside } = checkGateBlock(source, target);
  for (const phase of ['send', 'result']) {
    assert.ok(new RegExp(`\\baibiGate\\s*\\(\\s*\\{[^}]*phase:\\s*['"]${phase}['"]`).test(outside), `no production ${phase} call`);
  }
  if (/\.(swift|kt)$/.test(target)) checkEmbedding(source, outside, target.endsWith('.kt'));
}

// The Stargram offline XCTest carries its own copy. Returns a reason when there is no such test.
function checkStargramTest() {
  if (!fs.existsSync(path.resolve(root, STARGRAM_TEST))) return 'test file not present';
  const source = read(STARGRAM_TEST);
  const start = source.search(/func\s+testAIBIGateOffline\s*\(/);
  if (start < 0) return 'testAIBIGateOffline not present';
  const next = source.slice(start + 1).search(/\bfunc\s+test\w*\s*\(/);
  checkGateBlock(next < 0 ? source.slice(start) : source.slice(start, start + 1 + next), STARGRAM_TEST);
  return undefined;
}

// Runs a whole JS runtime against a fake composer to prove its production calls use live state.
function loadRuntime(file, id = 'synthetic') {
  const page = { login: false, challenge: false, error: false, stop: false, answer: '', clicks: 0, now: 1000 };
  const element = extra => Object.assign({
    getAttribute: () => null,
    getBoundingClientRect: () => ({ width: 1, height: 1 }),
    querySelector: () => null,
  }, extra);
  let form = null;
  const editor = element({
    nodeType: 1, tagName: 'TEXTAREA', value: '', isConnected: true, disabled: false, readOnly: false,
    focus() {}, dispatchEvent: () => true, closest: selector => (selector === 'form' ? form : null),
  });
  const button = element({
    type: 'submit', disabled: false, isConnected: true, textContent: '',
    getAttribute: name => (name === 'aria-label' ? 'Send' : null),
    click() { page.clicks += 1; },
  });
  const find = selector => {
    if (selector === 'in') return [editor];
    if (selector === 'send') return [button];
    if (selector === 'answer') return page.answer ? [element({ innerText: page.answer })] : [];
    return ['login', 'challenge', 'error', 'stop'].includes(selector) && page[selector]
      ? [element({ innerText: 'synthetic' })] : [];
  };
  form = element({ nodeType: 1, tagName: 'FORM', querySelector: s => find(s)[0] || null, querySelectorAll: find });
  editor.parentElement = form;
  const Event = class { constructor(type) { this.type = type; } };
  const HTMLElementType = function () {};
  const window = {
    getComputedStyle: () => ({ display: 'block', visibility: 'visible', opacity: '1' }),
    HTMLTextAreaElement: HTMLElementType,
    HTMLInputElement: HTMLElementType,
  };
  const context = vm.createContext({
    window,
    document: { readyState: 'complete', querySelector: s => find(s)[0] || null, querySelectorAll: find },
    location: { hostname: 'example.invalid', href: 'https://example.invalid/' },
    HTMLTextAreaElement: HTMLElementType,
    Event,
    InputEvent: Event,
    Date: { now: () => page.now },
  });
  vm.runInContext(read(file), context, { filename: file });
  const runtime = window.__AIBI_RUNTIME__;
  const config = {
    id,
    selectors: {
      promptInput: ['in'], submitButton: ['send'], stopButton: ['stop'], loginIndicator: ['login'],
      challengeIndicator: ['challenge'], errorBanner: ['error'], assistantMessage: ['answer'],
    },
  };
  // The runtime turns exceptions (e.g. a reference error) into `success: false` without a code.
  const call = (name, ...rest) => {
    const out = JSON.parse(runtime[name](config, ...rest));
    if (out.success === false && !out.code) throw new Error(`${name} threw: ${out.error}`);
    return out;
  };
  assert.strictEqual(call('injectPrompt', 'synthetic', false).success, true);
  return { page, button, runtime, call };
}

function checkRuntime(file, checks) {
  const sent = host => host.call('submitPrompt', 1).success;
  const assertBlocked = (host, name) => {
    assert.strictEqual(host.call('submitPrompt', 1).code, 'SEND_NOT_READY', name);
    assert.strictEqual(host.page.clicks, 0, name);
  };

  let host = loadRuntime(file);
  assert.strictEqual(sent(host), true, 'normal send');
  assert.strictEqual(host.call('submitPrompt', 2).data.pending, true, 'duplicate submit is pending');
  assert.strictEqual(host.call('injectPrompt', 'synthetic', true).code, 'SUBMISSION_PENDING', 'duplicate fill');
  assert.strictEqual(host.page.clicks, 1, 'one click only');

  host = loadRuntime(file);
  host.button.disabled = true;
  assertBlocked(host, 'delayed send');
  host.button.disabled = false;
  assert.strictEqual(sent(host), true, 'delayed send recovers');

  if (checks.finalSendAuth) {
    for (const marker of ['login', 'challenge']) {
      host = loadRuntime(file);
      host.page[marker] = true;
      assertBlocked(host, marker);
      host.page[marker] = false;
      assert.strictEqual(sent(host), true, `${marker} cleared`);
    }
  }

  if (checks.stagedBatch) {
    host = loadRuntime(file);
    assert.strictEqual(JSON.parse(host.runtime.beginAttachmentBatch({}, 2)).success, true);
    assertBlocked(host, 'partial attachment');
    host.runtime.clearAttachmentBatch();
    assert.strictEqual(sent(host), true, 'batch cleared');
  }

  host = loadRuntime(file);
  host.page.stop = true;
  assertBlocked(host, 'generation visible');
  host.page.stop = false;
  assertBlocked(host, 'generation latch');

  host = loadRuntime(file, 'gemini');
  for (const now of [1000, 1500]) {
    host.page.now = now;
    assertBlocked(host, 'gemini sampling');
  }
  host.page.now = 2000;
  if (checks.finalSendAuth) {
    host.page.login = true;
    assertBlocked(host, 'gemini auth at final decision');
    host.page.login = false;
    for (const now of [2500, 3000]) {
      host.page.now = now;
      assertBlocked(host, 'gemini sampling restarts');
    }
    host.page.now = 3500;
  }
  assert.strictEqual(sent(host), true, 'gemini normal send');
  assert.strictEqual(host.page.clicks, 1);

  host = loadRuntime(file);
  const observe = () => host.call('observeGeneration', 0).data;
  assert.strictEqual(observe().phase, 'WAITING', 'delayed answer');
  host.page.answer = '   ';
  assert.strictEqual(observe().phase, 'WAITING', 'blank answer');
  host.page.answer = 'first';
  host.page.stop = true;
  assert.strictEqual(observe().phase, 'GENERATING', 'streaming');
  host.page.answer = 'second';
  host.page.stop = false;
  assert.strictEqual(observe().phase, 'STABILIZING', 'replaced stream');
  assert.strictEqual(observe().rawText, 'second', 'latest text only');
  assert.strictEqual(host.call('observeGeneration', 1).data.phase, 'WAITING', 'prior answer is not fresh');
  host.page.error = true;
  assert.strictEqual(observe().phase, 'FAILED', 'provider error');
  host.page.error = false;
  host.page.challenge = true;
  assert.strictEqual(observe().phase, 'FALLBACK_REQUIRED', 'challenge');
}

let failed = 0;
function run(label, check) {
  try {
    const skipped = check();
    console.log(skipped ? `SKIP ${label}: ${skipped}` : `PASS ${label}`);
  } catch (error) {
    failed += 1;
    console.log(`FAIL ${label}: ${error.code === 'ENOENT' ? 'file not found' : error.message}`);
  }
}

for (const target of targets) run(target, () => checkTarget(target));
run('portable runtime behavior', () => checkRuntime(PORTABLE, PORTABLE_CHECKS));
if (!portableOnly) {
  run('Stargram offline gate test copy', checkStargramTest);
  run('HanTool runtime behavior (final-send login/challenge/batch not covered)',
    () => checkRuntime(HANTOOL_RUNTIME, HANTOOL_CHECKS));
}
if (installedMac) {
  for (const name of ['aibi-browser-runtime.js', 'aibi-providers.json']) {
    run(`installed HanTool ${name} matches ${HANTOOL_RESOURCES}`, () => {
      const installed = fs.readFileSync(path.join(INSTALLED_RESOURCES, name));
      assert.ok(installed.equals(fs.readFileSync(path.resolve(root, HANTOOL_RESOURCES, name))), 'installed file differs');
    });
  }
  run('installed HanTool runtime behavior (final-send login/challenge/batch not covered)',
    () => checkRuntime(path.join(INSTALLED_RESOURCES, 'aibi-browser-runtime.js'), HANTOOL_CHECKS));
}
console.log(`gate integration: ${targets.length} path(s), ${failed} failure(s)`);
process.exitCode = failed ? 1 : 0;
