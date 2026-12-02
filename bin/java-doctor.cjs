#!/usr/bin/env node
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { parseArgs } = require('node:util');
const { version } = require('../package.json');
const { scan } = require('./maven.cjs');
const { checkoutBase, newFindings } = require('./baseline.cjs');

const help = `Usage: java-doctor [project-directory] [options]

  --json                  Print a machine-readable report
  --ci                    Exit 1 for errors in the selected scope
  --base <git-ref>        Report only findings new since the Git merge base
  --spring-mode <mode>    Set transaction advice mode: proxy, aspectj, unknown
  --version               Print package version
  --help                  Show this help

Exit codes: 0 completed, 1 CI errors found, 2 operational error.`;

function collect(modules) {
  return modules.flatMap(m => m.findings.map(f => ({ module: m.module, ...f }))).sort((a, b) =>
    a.file.localeCompare(b.file) || a.line - b.line || a.column - b.column || a.rule.localeCompare(b.rule));
}

function terminal(report) {
  const label = report.scope === 'new' ? 'new findings' : 'findings';
  console.log('Java Doctor · ' + report.findings.length + ' ' + label + ' across ' + report.filesScanned + ' production Java files');
  for (const f of report.findings) {
    console.log(f.file + ':' + f.line + ':' + f.column + '  ' + f.severity + '  ' + f.rule + '\n  ' + f.message);
  }
  if (report.baseCommit) console.log('Matched ' + report.matchedExisting + ' existing findings against ' + report.baseCommit);
  for (const m of report.modules.filter(m => m.springStatus.startsWith('skipped-'))) {
    console.log(m.module + ' · Spring self-invocation check skipped (transaction mode: ' + m.springStatus.slice(8) + ')');
  }
}

function run() {
  const { values, positionals } = parseArgs({ allowPositionals: true, options: {
    json: { type: 'boolean' }, ci: { type: 'boolean' }, base: { type: 'string' },
    'spring-mode': { type: 'string' }, help: { type: 'boolean', short: 'h' }, version: { type: 'boolean' }
  }});
  if (values.help) { console.log(help); return 0; }
  if (values.version) { console.log(version); return 0; }
  if (positionals.length > 1) throw new Error('Expected at most one project directory. See --help.');
  const mode = values['spring-mode'];
  if (mode !== undefined && !['proxy', 'aspectj', 'unknown'].includes(mode)) throw new Error('Invalid --spring-mode. See --help.');
  if (values.base !== undefined && !values.base.trim()) throw new Error('Expected a Git ref after --base.');
  const project = fs.realpathSync(positionals[0] || '.');
  if (!fs.existsSync(path.join(project, 'pom.xml'))) throw new Error('No pom.xml in ' + project);
  const scratch = fs.mkdtempSync(path.join(fs.realpathSync(os.tmpdir()), 'java-doctor-'));
  try {
    const base = values.base && checkoutBase(project, values.base, scratch);
    const modules = scan(project, base ? base.root : undefined, scratch, 'current', mode);
    const current = collect(modules);
    const previous = base && base.hasPom ? collect(scan(base.directory, base.snapshot, scratch, 'previous', mode)) : [];
    const findings = base ? newFindings(current, previous) : current;
    const report = { schemaVersion: 1, scope: base ? 'new' : 'full', baseCommit: base ? base.commit : null,
      filesScanned: modules.reduce((sum, m) => sum + m.filesScanned, 0),
      modules: modules.map(({ module, filesScanned, springStatus }) => ({ module, filesScanned, springStatus })),
      matchedExisting: current.length - findings.length, findings };
    if (values.json) console.log(JSON.stringify(report, null, 2));
    else terminal(report);
    return values.ci && findings.some(f => f.severity === 'error') ? 1 : 0;
  } finally {
    fs.rmSync(scratch, { recursive: true, force: true });
  }
}

try {
  process.exitCode = run();
} catch (error) {
  console.error('Java Doctor: ' + error.message);
  process.exitCode = 2;
}
