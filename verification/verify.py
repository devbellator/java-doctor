#!/usr/bin/env python3
"""Exercise the packaged CLI against real Maven, PMD, Spring, and Git."""

from collections import Counter
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[1]
CLI = ROOT / "bin" / "java-doctor.cjs"
ENV = os.environ.copy()
HTTP_ADVISORY = "HttpSendAsyncJoinInLoop"
UNUSED_METHOD = "UnusedPrivateMethod"
UNUSED_LOCAL = "UnusedLocalVariable"
ADVISORIES = {HTTP_ADVISORY, UNUSED_METHOD, UNUSED_LOCAL}


def command(args, cwd, expected=0):
    result = subprocess.run(args, cwd=cwd, env=ENV, text=True, capture_output=True)
    assert result.returncode == expected, (
        f"{args} exited {result.returncode}, expected {expected}\n{result.stdout}\n{result.stderr}"
    )
    return result


def scan(project, *args, expected=0):
    result = command(["node", str(CLI), str(project), "--json", *args], project, expected)
    try:
        report = json.loads(result.stdout)
    except json.JSONDecodeError as error:
        raise AssertionError(f"CLI did not emit a single JSON document:\n{result.stdout}\n{result.stderr}") from error
    return report


def counts(report):
    return Counter(finding["rule"] for finding in report["findings"])


def main():
    with tempfile.TemporaryDirectory(prefix="java-doctor-verification-") as temporary:
        project = Path(temporary) / "fixture"
        shutil.copytree(ROOT / "verification" / "fixture", project)
        full = scan(project, "--spring-mode", "proxy", "--ci", expected=1)
        assert full["schemaVersion"] == 1, full
        expected_counts = {"DiscardedBigDecimalResult": 3, "ReturnFromFinallyBlock": 1,
                           "SpringRequiresNewSelfInvocation": 3, "UnclosedFilesStream": 5,
                           "SpringRequestDataInSingletonField": 4, "SwallowedInterruptedException": 6,
                           HTTP_ADVISORY: 3, UNUSED_METHOD: 2, UNUSED_LOCAL: 4}
        assert counts(full) == expected_counts, full
        fixture_sources = project / "src/main/java/fixture"
        sources = list(fixture_sources.glob("*.java"))
        assert full["filesScanned"] == len(sources) == 9, full
        expected_locations = Counter()
        for source in sources:
            for number, line in enumerate(source.read_text(encoding="utf-8").splitlines(), 1):
                if "// expect " in line:
                    expected_locations[source.name, number, line.split("// expect ")[1].strip()] += 1
        actual = Counter((Path(f["file"]).name, f["line"], f["rule"]) for f in full["findings"])
        assert actual == expected_locations, (actual - expected_locations, expected_locations - actual)
        assert any(module["springStatus"] == "enabled" for module in full["modules"]), full
        for finding in full["findings"]:
            assert finding["line"] > 0 and finding["column"] > 0 and finding["message"], finding
            assert finding["severity"] == ("advisory" if finding["rule"] in ADVISORIES else "error"), finding
        for mode, status in (("unknown", "skipped-unknown"), ("aspectj", "skipped-aspectj")):
            report = scan(project, "--spring-mode", mode)
            assert counts(report) == {k: v for k, v in expected_counts.items() if k != "SpringRequiresNewSelfInvocation"}, report
            assert any(module["springStatus"] == status for module in report["modules"]), report
        terminal = command(["node", str(CLI), str(project), "--spring-mode", "proxy"], project)
        assert "error  DiscardedBigDecimalResult" in terminal.stdout, terminal.stdout
        assert "advisory  HttpSendAsyncJoinInLoop" in terminal.stdout, terminal.stdout
        pom = project / "pom.xml"
        original_pom = pom.read_text(encoding="utf-8")
        pom.write_text(original_pom.replace("<properties>", "<properties><javaDoctor.springMode>proxy</javaDoctor.springMode>", 1), encoding="utf-8")
        configured = scan(project)
        assert counts(configured) == counts(full), configured
        overridden = scan(project, "--spring-mode", "unknown")
        assert "SpringRequiresNewSelfInvocation" not in counts(overridden), overridden
        pom.write_text(original_pom, encoding="utf-8")
        advisory_only = Path(temporary) / "advisory-only"
        advisory_src = advisory_only / "src/main/java/fixture"
        advisory_src.mkdir(parents=True)
        for filename in ("HttpLoopCases.java", "UnusedCodeCases.java"):
            shutil.copy(fixture_sources / filename, advisory_src)
        before_dependencies, _, rest = original_pom.partition("<dependencies>")
        (advisory_only / "pom.xml").write_text(before_dependencies + rest.split("</dependencies>")[1], encoding="utf-8")
        advisory_report = scan(advisory_only, "--ci")
        assert counts(advisory_report) == {HTTP_ADVISORY: 3, UNUSED_METHOD: 2, UNUSED_LOCAL: 3}, advisory_report
        assert advisory_report["modules"][0]["springStatus"] == "not-applicable", advisory_report
        print("PASS: precise rules, Spring modes, structured/terminal reports, and CI exit status", flush=True)

        command(["git", "init", "-q"], project)
        command(["git", "config", "user.name", "Java Doctor Verification"], project)
        command(["git", "config", "user.email", "verification@example.invalid"], project)
        (project / ".gitignore").write_text("target/\n", encoding="utf-8")
        command(["git", "add", "."], project)
        command(["git", "commit", "-qm", "Baseline fixture"], project)
        base = command(["git", "rev-parse", "HEAD"], project).stdout.strip()
        decimals = project / "src/main/java/fixture/DecimalCases.java"
        original = decimals.read_text(encoding="utf-8")
        decimals.write_text("// Move existing findings without changing their identity.\n" + original, encoding="utf-8")
        moved = scan(project, "--spring-mode", "proxy", "--ci", "--base", base)
        assert not moved["findings"], moved
        assert moved["matchedExisting"] == sum(counts(full).values()), moved
        http = fixture_sources / "HttpLoopCases.java"
        original_http = http.read_text(encoding="utf-8")
        join = "client.sendAsync(request, BodyHandlers.discarding()).join();"
        http.write_text(original_http.replace(join, join + "\n            " + join, 1), encoding="utf-8")
        new_advisory = scan(project, "--spring-mode", "proxy", "--ci", "--base", base)
        assert counts(new_advisory) == {HTTP_ADVISORY: 1}, new_advisory
        assert new_advisory["matchedExisting"] == sum(counts(full).values()), new_advisory
        http.write_text(original_http, encoding="utf-8")
        unused = fixture_sources / "UnusedCodeCases.java"
        used = unused.read_text(encoding="utf-8")
        unused.write_text(used.replace("this::readCount", "() -> 5").replace("return retained;", "return value;"), encoding="utf-8")
        removed_uses = scan(project, "--spring-mode", "proxy", "--ci", "--base", base)
        assert counts(removed_uses) == {UNUSED_METHOD: 1, UNUSED_LOCAL: 1}, removed_uses
        assert removed_uses["matchedExisting"] == sum(counts(full).values()), removed_uses
        unused.write_text(used, encoding="utf-8")
        interruptions = fixture_sources / "InterruptCases.java"
        handled = interruptions.read_text(encoding="utf-8")
        interruptions.write_text(handled.replace("            Thread.currentThread().interrupt();\n", "", 1), encoding="utf-8")
        swallowed = scan(project, "--spring-mode", "proxy", "--ci", "--base", base, expected=1)
        assert counts(swallowed) == {"SwallowedInterruptedException": 1}, swallowed
        assert swallowed["matchedExisting"] == sum(counts(full).values()), swallowed
        interruptions.write_text(handled, encoding="utf-8")
        decimals.write_text(decimals.read_text(encoding="utf-8").replace(
            "        amount.add(BigDecimal.ONE);", "        amount.add(BigDecimal.ONE);\n        amount.add(BigDecimal.ONE);", 1), encoding="utf-8")
        added = scan(project, "--spring-mode", "proxy", "--ci", "--base", base, expected=1)
        assert counts(added) == {"DiscardedBigDecimalResult": 1}, added
        assert added["matchedExisting"] == sum(counts(full).values()), added
        print("PASS: Git baseline preserves moved findings and detects an identical new occurrence", flush=True)

        decimals.write_text(original + "\nthis does not compile\n", encoding="utf-8")
        broken = command(["node", str(CLI), str(project), "--json"], project, expected=2)
        assert broken.stderr.strip() or broken.stdout.strip(), broken
        command(["node", str(CLI), str(project), "--spring-mode", "invalid"], project, expected=2)
        print("PASS: compilation and argument failures use operational exit status", flush=True)


if __name__ == "__main__":
    main()
