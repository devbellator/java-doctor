# Java Doctor

Java Doctor scans production Java in Maven builds. Six checks report correctness errors. Three advisories flag sequential HTTP requests, unused private helpers, and unread local variables. Only errors can fail a pull request. [JUnit Doctor](https://github.com/devbellator/junit-doctor) covers Java test sources.

## Run a scan

From a Java Doctor checkout, install the CLI with its bundled scanner. Then run it against a directory containing a `pom.xml`.

```sh
npm install -g .
java-doctor path/to/maven-project
```

Java Doctor runs on macOS and Linux. It requires Node.js 18.3+ with npm, Git for the GitHub install and baseline comparison, a project-compatible JDK 17+, and Maven 3.9.9+ or a compatible executable Maven wrapper. The first run may download Maven dependencies.

```sh
java-doctor path/to/maven-project --json
java-doctor . --spring-mode proxy
java-doctor . --base origin/main --ci
```

The scanner compiles the Maven reactor and analyzes each module's configured production Java roots. It skips source roots registered under the module build directory and leaves test roots to JUnit Doctor. Each finding includes the module, rule, severity, source path, line, column, and diagnostic.

## Checks

| Rule | What triggers it | Typical fix |
| --- | --- | --- |
| `DiscardedBigDecimalResult` | A standalone call resolves to the single-`BigDecimal` overload of `add`, `subtract`, or `multiply` on `java.math.BigDecimal`. | Assign or return the result, for example `total = total.add(tax)`. |
| `ReturnFromFinallyBlock` | PMD detects a return from a `finally` block. That return can replace a pending return value or swallow an exception. | Move the return outside `finally` and keep cleanup in the block. |
| `SwallowedInterruptedException` | An empty catch explicitly names `java.lang.InterruptedException` and execution resumes work or repeats a loop. A worker can miss a cancellation request. | Propagate the exception, or restore the flag with `Thread.currentThread().interrupt()` and exit the task. |
| `SpringRequiresNewSelfInvocation` | In confirmed proxy mode, a call on implicit or explicit `this` resolves to a method on the same directly stereotyped bean class, directly annotated with Spring's `@Transactional(propagation = REQUIRES_NEW)`. | Move the transaction boundary to a proxy-eligible method on an injected collaborator and call through that proxy. |
| `UnclosedFilesStream` | A stream from `Files.lines`, `list`, `walk`, or `find` is discarded or consumed without closing, as in `return Files.lines(path).count();`. | Put the stream in try-with-resources and run the terminal operation inside the block. |
| `SpringRequestDataInSingletonField` | A handler in a singleton Spring controller writes a `Principal` or Spring `WebRequest` (including subtypes) directly to its own instance field. Concurrent requests share that field. | Keep the value in the handler and pass it to the code that needs it. |
| `HttpSendAsyncJoinInLoop` (advisory) | A loop immediately calls `join()` on a JDK `HttpClient.sendAsync(...)` result. The next iteration waits for the response. | Keep the wait if order or rate limits require it. Consider bounded concurrency for independent requests. |
| `UnusedPrivateMethod` (advisory) | A private method has no visible call or method reference outside its own body. | Check for reflective or configured callers before removing it. |
| `UnusedLocalVariable` (advisory) | An ordinary block-local variable is declared or written, but its value is never used. | Check for a missing use. When removing a binding, preserve any side effects in its initializer or later assignments. |

The private-method advisory skips annotated methods, declarations without bodies, Java serialization hooks, and names that occur as exact string literals in the same source file. Callers configured elsewhere or looked up by a dynamically built name can still produce a finding. The local-variable advisory skips resource declarations, loop-header and pattern bindings, and names beginning with `ignored` or `unused`. Both checks use PMD's symbol analysis. [PMD rules](https://github.com/pmd/pmd/blob/pmd_releases/7.30.0/pmd-java/src/main/resources/category/java/bestpractices.xml)

The interruption check includes comment-only handlers and explicit multi-catch alternatives. It looks for a subsequent expression statement, a local initialized by a direct method or constructor call, or another loop iteration. Storing `Thread.currentThread()` in a local variable does not count as work. If the next action calls `Thread.interrupt()`, the receiver may be the current thread and the check stays quiet. It also stops at a return, throw, method or lambda boundary, intervening nonempty `finally` block, or branch whose continuation it cannot establish. [JDK interruption contract](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Thread.html#interrupt())

The file-stream check follows a stream pipeline and a locally initialized variable. It treats returning or passing a stream to other code as a possible ownership transfer. A close on one branch can suppress a diagnostic on another branch.

The controller check uses direct Spring MVC controller and mapping annotations. It recognizes the default singleton scope and an explicit `@Scope("singleton")`. It skips composed scope annotations, including `@RequestScope`, and cannot see external bean-scope overrides. A handler can still store ordinary request payloads, such as a new site banner. The HTTP check recognizes an immediate JDK call pair inside an explicit loop. It skips deferred callbacks, one-time loop inputs, and joins on previously started futures.

The decimal rule leaves out chained or consumed results, unrelated types, and overloads that take a `MathContext`. The transaction rule covers concrete component candidates with a direct `@Component`, `@Service`, `@Repository`, `@Controller`, `@RestController`, or `@Configuration`. Inherited declarations, composed annotations, programmatic registrations, and unresolved calls are outside its scope.

[BigDecimal arithmetic](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/math/BigDecimal.html) · [PMD's finally rule](https://docs.pmd-code.org/pmd-doc-7.30.0/pmd_rules_java_errorprone.html#returnfromfinallyblock) · [Spring transaction advice modes](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html)

[JDK file streams](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/nio/file/Files.html#lines(java.nio.file.Path)) · [Spring bean scopes](https://docs.spring.io/spring-framework/reference/core/beans/factory-scopes.html) · [JDK asynchronous HTTP](https://docs.oracle.com/en/java/javase/21/docs/api/java.net.http/java/net/http/HttpClient.html)

### Enable the Spring transaction check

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
| `0` | Scan completed. With `--ci`, the selected scope contains zero errors. Advisories still appear in the report. |
| `1` | `--ci` found an error. With `--base`, only new errors count. |
| `2` | Invalid arguments, missing Git history, or a Maven or analysis failure. See stderr. |

A successful `--json` scan emits one JSON document on stdout, including when findings trigger exit code 1. The schema includes `schemaVersion`, `scope`, `baseCommit`, `filesScanned`, `modules`, `matchedExisting`, and `findings`. Every finding has a `severity` of `error` or `advisory`.

## Build and verify

The npm package includes the versioned Maven plugin JAR. From a source checkout, rebuild the scanner, copy the JAR, and exercise the CLI with real Maven, Spring, and Git fixtures. The test command also requires Python 3.

```sh
mvn clean package
cp target/java-doctor-maven-plugin-0.2.0.jar lib/
npm test
npm pack --dry-run
```

The CLI design draws on an REA analysis of the published React Doctor and JUnit Doctor launchers. The verification fixture exercises Java Doctor's own behavior. [REA inputs and results](verification/rea.md)
