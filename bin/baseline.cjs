const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');

function git(cwd, args) {
  return execFileSync('git', args, { cwd, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }).trim();
}

function checkoutBase(project, ref, scratch) {
  const root = git(project, ['rev-parse', '--show-toplevel']);
  const target = git(root, ['rev-parse', '--verify', '--end-of-options', ref + '^{commit}']);
  const commit = git(root, ['merge-base', 'HEAD', target]);
  const snapshot = path.join(scratch, 'base');
  git(root, ['clone', '--quiet', '--local', '--no-checkout', '--', root, snapshot]);
  git(snapshot, ['-c', 'advice.detachedHead=false', 'checkout', '--quiet', '--detach', commit]);
  const directory = path.join(snapshot, path.relative(root, project));
  return { root, snapshot, directory, commit, hasPom: fs.existsSync(path.join(directory, 'pom.xml')) };
}

function key(finding) {
  return JSON.stringify([finding.module, finding.file, finding.rule, finding.fingerprint]);
}

function newFindings(current, baseline) {
  const counts = new Map();
  for (const finding of baseline) {
    const id = key(finding);
    counts.set(id, (counts.get(id) || 0) + 1);
  }
  return current.filter(finding => {
    const id = key(finding);
    const remaining = counts.get(id) || 0;
    if (remaining === 0) return true;
    counts.set(id, remaining - 1);
    return false;
  });
}

module.exports = { checkoutBase, newFindings };
