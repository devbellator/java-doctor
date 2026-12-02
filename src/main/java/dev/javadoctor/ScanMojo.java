package dev.javadoctor;

import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.lang.document.TextFile;
import net.sourceforge.pmd.lang.rule.RulePriority;
import net.sourceforge.pmd.reporting.RuleViolation;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

/** Checks this module's production Java sources. */
@Mojo(name = "scan", requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public final class ScanMojo extends AbstractMojo {
    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    /** Effective transaction advice mode for this module. */
    @Parameter(property = "javaDoctor.springMode", defaultValue = "unknown")
    private String springMode;

    @Parameter(property = "javaDoctor.reportsDirectory")
    private File reportsDirectory;

    @Parameter(property = "javaDoctor.projectRoot", defaultValue = "${project.basedir}", required = true)
    private File projectRoot;

    record Finding(String rule, String severity, String file, int line, int column, int endLine, int endColumn,
                   String message, String fingerprint) {}
    record ModuleReport(String module, int filesScanned, String springStatus, List<Finding> findings) {}

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var result = scan();
            String json = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(result) + "\n";
            if (reportsDirectory != null) {
                Files.writeString(Files.createTempFile(reportsDirectory.toPath(), "module-", ".json"), json);
            } else {
                var directory = Path.of(project.getBuild().getDirectory());
                Files.createDirectories(directory);
                var output = directory.resolve("java-doctor.json");
                var temp = Files.createTempFile(directory, "java-doctor-", ".tmp");
                try {
                    Files.writeString(temp, json);
                    try {
                        Files.move(temp, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException e) {
                        Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(temp);
                }
                getLog().info("Java Doctor found " + result.findings().size() + " issue(s). Report: " + output);
            }
        } catch (Exception e) {
            throw new MojoExecutionException("Java Doctor scan failed: " + e.getMessage(), e);
        }
    }

    private String springStatus() {
        if (!Set.of("unknown", "proxy", "aspectj").contains(springMode)) {
            throw new IllegalArgumentException("javaDoctor.springMode expects proxy, aspectj or unknown");
        }
        boolean hasSpringTx = project.getArtifacts().stream().anyMatch(a ->
                a.getGroupId().equals("org.springframework") && a.getArtifactId().equals("spring-tx"));
        if (!hasSpringTx) return "not-applicable";
        return springMode.equals("proxy") ? "enabled" : "skipped-" + springMode;
    }

    private ModuleReport scan() throws Exception {
        var config = new PMDConfiguration();
        config.setIgnoreIncrementalAnalysis(true);
        config.setThreads(1);
        config.setSourceEncoding(Charset.forName(project.getProperties().getProperty("project.build.sourceEncoding", "UTF-8")));
        var classpath = new ArrayList<String>();
        classpath.add(Path.of(System.getProperty("java.home"), "lib", "jrt-fs.jar").toString());
        project.getCompileClasspathElements().stream().filter(p -> Files.exists(Path.of(p))).forEach(classpath::add);
        config.setAuxClasspath(String.join(File.pathSeparator, classpath));
        String status = springStatus();
        try (var analysis = PmdAnalysis.create(config)) {
            var loader = analysis.newRuleSetLoader().loadResourcesWith(getClass().getClassLoader());
            analysis.addRuleSet(loader.loadFromResource("java-doctor.xml"));
            if (status.equals("enabled")) analysis.addRuleSet(loader.loadFromResource("java-doctor-spring.xml"));
            var buildDirectory = Path.of(project.getBuild().getDirectory()).toAbsolutePath().normalize();
            for (String root : project.getCompileSourceRoots()) {
                var dir = Path.of(root).toAbsolutePath().normalize();
                if (Files.isDirectory(dir) && !dir.startsWith(buildDirectory)) analysis.files().addDirectory(dir);
            }
            var files = analysis.files().getCollectedFiles();
            var report = analysis.performAnalysisAndCollectReport();
            if (!report.getProcessingErrors().isEmpty()) {
                var error = report.getProcessingErrors().get(0);
                throw new IOException(error.getFileId() + ": " + error.getMsg(), error.getError());
            }
            if (!report.getConfigurationErrors().isEmpty() || analysis.getReporter().numErrors() > 0) {
                throw new IOException("PMD reported an analysis or configuration error");
            }
            var byFile = report.getViolations().stream().collect(java.util.stream.Collectors.groupingBy(RuleViolation::getFileId));
            var findings = new ArrayList<Finding>();
            for (TextFile file : files) {
                var violations = byFile.get(file.getFileId());
                if (violations == null) continue;
                var path = Path.of(file.getFileId().getAbsolutePath());
                try (var source = TextFile.forPath(path, config.getSourceEncoding(), file.getLanguageVersion());
                     var document = TextDocument.create(source)) {
                    for (var violation : violations) findings.add(finding(violation, document));
                }
            }
            findings.sort(Comparator.comparing(Finding::file).thenComparingInt(Finding::line)
                    .thenComparingInt(Finding::column).thenComparing(Finding::rule));
            return new ModuleReport(project.getGroupId() + ":" + project.getArtifactId(), files.size(), status, findings);
        }
    }

    private Finding finding(RuleViolation violation, TextDocument document) throws Exception {
        var absolute = Path.of(violation.getFileId().getAbsolutePath()).toAbsolutePath().normalize();
        String file = projectRoot.toPath().toAbsolutePath().normalize().relativize(absolute).toString().replace(File.separatorChar, '/');
        var location = violation.getLocation();
        String source = document.sliceOriginalText(location.getRegionInFile()).toString();
        var info = violation.getAdditionalInfo();
        String identity = String.join("\0", info.getOrDefault(RuleViolation.PACKAGE_NAME, ""),
                info.getOrDefault(RuleViolation.CLASS_NAME, ""), info.getOrDefault(RuleViolation.METHOD_NAME, ""), source);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8)));
        var rule = violation.getRule();
        String severity = rule.getPriority().getPriority() > RulePriority.MEDIUM.getPriority() ? "advisory" : "error";
        return new Finding(rule.getName(), severity, file, violation.getBeginLine(), violation.getBeginColumn(),
                violation.getEndLine(), violation.getEndColumn(), violation.getDescription(), hash);
    }
}
