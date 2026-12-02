# Java Doctor

Find three correctness issues in production Java sources in Maven builds. Use the terminal report during development or gate a pull request on new findings. [JUnit Doctor](https://github.com/devbellator/junit-doctor) covers Java test sources.

## Run a scan

Install the tagged release from GitHub. From a directory containing a `pom.xml`, run the scanner.

```sh
npm install -g github:devbellator/java-doctor#v0.1.0
java-doctor
```

Java Doctor runs on macOS and Linux. It requires Node.js 18.3+ with npm, Git for the GitHub install and baseline comparison, a project-compatible JDK 17+, and Maven 3.9.9+ or a compatible executable Maven wrapper. The first run may download Maven dependencies.

```sh
java-doctor path/to/maven-project --json
java-doctor . --spring-mode proxy
java-doctor . --base origin/main --ci
```

The scanner compiles the Maven reactor and analyzes each module's configured production Java roots. It skips source roots registered under the module build directory and leaves test roots to JUnit Doctor. Each finding includes the module, rule, source path, line, column, and diagnostic.

## Checks

| Rule | What triggers it | Typical fix |
| --- | --- | --- |
| `DiscardedBigDecimalResult` | A standalone call resolves to the single-`BigDecimal` overload of `add`, `subtract`, or `multiply` on `java.math.BigDecimal`. | Assign or return the result, for example `total = total.add(tax)`. |
| `ReturnFromFinallyBlock` | PMD detects a return from a `finally` block. That return can replace a pending return value or swallow an exception. | Move the return outside `finally` and keep cleanup in the block. |
| `SpringRequiresNewSelfInvocation` | In confirmed proxy mode, a call on implicit or explicit `this` resolves to a method on the same directly stereotyped bean class, directly annotated with Spring's `@Transactional(propagation = REQUIRES_NEW)`. | Move the transaction boundary to a proxy-eligible method on an injected collaborator and call through that proxy. |

The decimal rule leaves out chained or consumed results, unrelated types, and overloads that take a `MathContext`. The Spring rule covers concrete component candidates with a direct `@Component`, `@Service`, `@Repository`, `@Controller`, `@RestController`, or `@Configuration`. Inherited declarations, composed annotations, programmatic registrations, and unresolved calls are outside its scope.

[BigDecimal arithmetic](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/math/BigDecimal.html) · [PMD's finally rule](https://docs.pmd-code.org/pmd-doc-7.30.0/pmd_rules_java_errorprone.html#returnfromfinallyblock) · [Spring transaction advice modes](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html)

### Enable the Spring check

When you know a module uses proxy-based transaction management, declare that premise in its Maven POM. This setting configures Java Doctor's analysis. Spring continues to use the application's transaction configuration.

```xml
<properties>
  <javaDoctor.springMode>proxy</javaDoctor.springMode>
</properties>
```

The CLI option `--spring-mode proxy|aspectj|unknown` overrides the POM for all modules in both trees. Prefer the module property in a mixed reactor. The report records whether each module enabled the check, skipped it for unknown or AspectJ mode, or lacked a compile dependency on `org.springframework:spring-tx`. Unknown is the default.

## Gate a pull request

Fetch the target ref and enough history to compute its merge base with `HEAD`. Run the following in a build environment you trust with both revisions. Maven executes the wrapper, extensions, and build plugins configured by each tree.

```sh
java-doctor . --base origin/main --ci --json
```

The CLI scans the current working tree, including staged, unstaged, and untracked production Java files in the selected roots. It checks out the merge base in a temporary directory, scans the same project there, and compares finding counts. A project added since the base starts with an empty baseline.

Matching uses the module, relative path, rule, enclosing names supplied by PMD, and exact reported source expression. Moving an unchanged expression down a file preserves the match. Adding a second identical occurrence leaves one new finding. For indistinguishable occurrences the report consumes matches in source order. File renames, changed expressions, and changed rule configuration can produce new findings.

| Exit code | Meaning |
| --- | --- |
| `0` | Scan completed. With `--ci`, the selected scope is clean. |
| `1` | `--ci` found issues. With `--base`, only new findings count. |
| `2` | Invalid arguments, missing Git history, or a Maven or analysis failure. See stderr. |

A successful `--json` scan emits one JSON document on stdout, including when findings trigger exit code 1. The schema includes `schemaVersion`, `scope`, `baseCommit`, `filesScanned`, `modules`, `matchedExisting`, and `findings`.

## Build and verify

The npm package includes the versioned Maven plugin JAR. From a source checkout, rebuild the scanner, copy the JAR, and exercise the CLI with real Maven, Spring, and Git fixtures. The test command also requires Python 3.

```sh
mvn package
cp target/java-doctor-maven-plugin-0.1.0.jar lib/
npm test
npm pack --dry-run
```

The CLI design draws on an REA analysis of the published React Doctor and JUnit Doctor launchers. The verification fixture exercises Java Doctor's own behavior. [REA inputs and results](verification/rea.md)
