const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { version } = require('../package.json');

const plugin = 'dev.javadoctor:java-doctor-maven-plugin:' + version;
const bundle = path.resolve(__dirname, '..');

function mavenExecutable(project, boundary) {
  let directory = project;
  while (true) {
    const wrapper = path.join(directory, 'mvnw');
    if (fs.existsSync(wrapper)) return wrapper;
    const parent = path.dirname(directory);
    if (directory === boundary || directory === parent) return 'mvn';
    directory = parent;
  }
}

function maven(project, boundary, log, args) {
  const descriptor = fs.openSync(log, 'w');
  let result;
  try {
    result = spawnSync(mavenExecutable(project, boundary), ['-B', '-ntp', '-q', ...args], {
      cwd: project, stdio: ['ignore', descriptor, descriptor]
    });
  } finally {
    fs.closeSync(descriptor);
  }
  if (result.error) throw result.error;
  if (result.status !== 0) {
    const fd = fs.openSync(log, 'r');
    try {
      const size = fs.fstatSync(fd).size;
      const buffer = Buffer.alloc(Math.min(size, 16384));
      fs.readSync(fd, buffer, 0, buffer.length, size - buffer.length);
      throw new Error('Maven failed in ' + project + '\n' + buffer.toString('utf8').trim());
    } finally {
      fs.closeSync(fd);
    }
  }
}

function scan(project, boundary, scratch, name, mode) {
  const output = fs.mkdtempSync(path.join(scratch, name + '-reports-'));
  const log = path.join(scratch, name + '.log');
  // Each tree can select its own Maven settings and local repository.
  maven(project, boundary, log, ['-N', 'org.apache.maven.plugins:maven-install-plugin:3.1.4:install-file',
    '-Dfile=' + path.join(bundle, 'lib', 'java-doctor-maven-plugin-' + version + '.jar'),
    '-DpomFile=' + path.join(bundle, 'pom.xml')]);
  const args = ['compile', plugin + ':scan', '-DjavaDoctor.projectRoot=' + project,
    '-DjavaDoctor.reportsDirectory=' + output];
  if (mode) args.push('-DjavaDoctor.springMode=' + mode);
  maven(project, boundary, log, args);
  const modules = fs.readdirSync(output).map(file => JSON.parse(fs.readFileSync(path.join(output, file), 'utf8')));
  if (!modules.length) throw new Error('Maven completed without a Java Doctor report.');
  return modules.sort((a, b) => a.module.localeCompare(b.module));
}

module.exports = { scan };
