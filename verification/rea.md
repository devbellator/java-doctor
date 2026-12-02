# REA inputs and results

Java Doctor borrows two behaviors from React Doctor and JUnit Doctor. Source-located CLI findings work in a terminal and in JSON. A pull request can introduce a new finding even if the same rule already fired in the file.

REA 7.0.0 analyzed the following entry points using its JavaScript application analysis in structure-only mode.

| Subject | Selected file | Parsed files | Visited AST nodes | Parse failures |
| --- | --- | ---: | ---: | ---: |
| npm `react-doctor@0.9.23` | `dist/cli.js` | 1 | 14,894 | 0 |
| JUnit Doctor 0.2.0 | `bin/junit-doctor.cjs` | 1 | 922 | 0 |
| Java Doctor 0.2.0 | `bin/java-doctor.cjs` | 1 | 691 | 0 |

The REA SHA-256 for the installed React Doctor artifact was `01c7ebb1c27a983e558dedf8350fca0dbbe6ac09b1bc1ec4d2d67e03536899b1`. The JUnit Doctor source revision was [b49363b](https://github.com/devbellator/junit-doctor/tree/b49363b002af45f677e065936029a9a46cc3757a).

To repeat the static passes, place the Java Doctor checkout under test at `java-doctor/` in a temporary directory. From that directory, install the pinned packages and select the entry points.

```sh
npm install --ignore-scripts --no-save rea-agents@7.0.0 react-doctor@0.9.23
git clone https://github.com/devbellator/junit-doctor.git
git -C junit-doctor checkout b49363b002af45f677e065936029a9a46cc3757a
node_modules/.bin/rea analyze-javascript-application node_modules/react-doctor \
  --source-path dist/cli.js --semantic-analysis structure-only \
  --detail summary --evidence_output react-evidence.json --json
node_modules/.bin/rea analyze-javascript-application junit-doctor/bin \
  --source-path junit-doctor.cjs --semantic-analysis structure-only \
  --detail summary --evidence_output junit-evidence.json --json
node_modules/.bin/rea analyze-javascript-application java-doctor/bin \
  --source-path java-doctor.cjs --semantic-analysis structure-only \
  --detail summary --evidence_output java-evidence.json --json
```

Each pass selected one launcher. Prior executed React Doctor fixtures supplied the behavioral precedent for matching a moved violation and reporting a new one. Java Doctor implements those cases with two Maven scans and verifies its own exit codes and diagnostics in [the integration suite](verify.py). REA is a development tool. Installed copies of Java Doctor use PMD for Java analysis.

[REA](https://github.com/morluto/rea) · [React Doctor](https://github.com/millionco/react-doctor) · [JUnit Doctor](https://github.com/devbellator/junit-doctor)
