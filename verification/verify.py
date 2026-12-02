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
        full = scan(project, "--spring-mode", "proxy")
        assert full["schemaVersion"] == 1, full
        assert full["filesScanned"] == 4, full
        assert counts(full) == {"DiscardedBigDecimalResult": 3, "ReturnFromFinallyBlock": 1,
                                "SpringRequiresNewSelfInvocation": 3}, full
        expected_locations = set()
        cases = {
            "DecimalCases.java": ("amount.add(BigDecimal.ONE);", "amount.subtract(BigDecimal.ONE);", "amount.multiply(BigDecimal.TEN);"),
            "FinallyCases.java": ("return 2;",),
            "PaymentService.java": ("save(1);", "this.save(2);", "saveQualified();"),
        }
        for filename, expressions in cases.items():
            source = (project / "src/main/java/fixture" / filename).read_text(encoding="utf-8")
            expected_locations.update((filename, number) for number, line in enumerate(source.splitlines(), 1)
                                      if line.strip() in expressions)
        assert {(Path(item["file"]).name, item["line"]) for item in full["findings"]} == expected_locations, full
        assert any(module["springStatus"] == "enabled" for module in full["modules"]), full
        for finding in full["findings"]:
            assert finding["line"] > 0 and finding["column"] > 0 and finding["message"], finding
        scan(project, "--spring-mode", "proxy", "--ci", expected=1)
        for mode, status in (("unknown", "skipped-unknown"), ("aspectj", "skipped-aspectj")):
            report = scan(project, "--spring-mode", mode)
            assert counts(report) == {"DiscardedBigDecimalResult": 3, "ReturnFromFinallyBlock": 1}, report
            assert any(module["springStatus"] == status for module in report["modules"]), report
        terminal = command(["node", str(CLI), str(project), "--spring-mode", "proxy"], project)
        assert "DiscardedBigDecimalResult" in terminal.stdout, terminal.stdout
        assert "SpringRequiresNewSelfInvocation" in terminal.stdout, terminal.stdout
        pom = project / "pom.xml"
        original_pom = pom.read_text(encoding="utf-8")
        pom.write_text(original_pom.replace("<properties>", "<properties><javaDoctor.springMode>proxy</javaDoctor.springMode>", 1), encoding="utf-8")
        configured = scan(project)
        assert counts(configured) == counts(full), configured
        overridden = scan(project, "--spring-mode", "unknown")
        assert "SpringRequiresNewSelfInvocation" not in counts(overridden), overridden
        pom.write_text(original_pom, encoding="utf-8")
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
