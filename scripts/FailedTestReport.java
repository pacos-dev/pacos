import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

class FailedTestReport {

    private static final Pattern AUTHORIZATION = Pattern.compile(
            "(?i)(authorization\\s*[:=]\\s*(?:bearer|basic)\\s+)[^\\s,;]+");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)((?:password|passwd|token|secret|api[_-]?key)\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;]+)");
    private static final Pattern URL_CREDENTIALS = Pattern.compile("(https?://)[^\\s/@:]+:[^\\s/@]+@");
    private static final Pattern GITHUB_TOKEN = Pattern.compile(
            "(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,})");

    public static void main(String[] args) throws Exception {
        if (args.length != 5 || !args[2].matches("[a-f0-9]{40}")
                || !args[3].matches("[0-9]+") || !args[4].matches("[0-9]+")) {
            throw new IllegalArgumentException("Expected workspace, output, commit SHA, build number and Maven exit code");
        }
        Path workspace = Path.of(args[0]).toAbsolutePath().normalize();
        Path output = Path.of(args[1]);
        FileTime started = Files.getLastModifiedTime(workspace.resolve(".jenkins/test-start"));
        List<String> failures = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        int reports = 0;
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setExpandEntityReferences(false);
        factory.setXIncludeAware(false);

        try (Stream<Path> paths = Files.walk(workspace)) {
            for (Path path : paths.filter(FailedTestReport::isTestReport).sorted().toList()) {
                if (Files.isSymbolicLink(path) || Files.getLastModifiedTime(path).compareTo(started) < 0) {
                    continue;
                }
                reports++;
                String relative = workspace.relativize(path).toString();
                try {
                    var document = factory.newDocumentBuilder().parse(path.toFile());
                    var cases = document.getElementsByTagName("testcase");
                    for (int i = 0; i < cases.getLength(); i++) {
                        Element test = (Element) cases.item(i);
                        for (Node node = test.getFirstChild(); node != null; node = node.getNextSibling()) {
                            if (node instanceof Element result
                                    && ("failure".equals(result.getTagName()) || "error".equals(result.getTagName()))) {
                                failures.add(format(relative, test, result));
                                break;
                            }
                        }
                    }
                } catch (Exception exception) {
                    warnings.add("Could not parse " + relative + " (" + exception.getClass().getSimpleName() + ")");
                }
            }
        }

        StringBuilder report = new StringBuilder()
                .append("PacOS failed test report\n")
                .append("Commit: ").append(args[2]).append('\n')
                .append("Build: ").append(args[3]).append('\n')
                .append("Maven exit code: ").append(args[4]).append('\n')
                .append("JUnit reports: ").append(reports).append('\n')
                .append("Failed tests: ").append(failures.size()).append("\n\n");
        if (failures.isEmpty()) {
            report.append("No failing test case was found in the current build XML reports. ")
                    .append("A compilation failure, interrupted test run or other Maven failure may be responsible.\n");
        }
        failures.forEach(failure -> report.append(failure).append("\n\n"));
        warnings.forEach(warning -> report.append("WARNING: ").append(warning).append('\n'));
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.writeString(output, redact(report.toString()), StandardCharsets.UTF_8);
        System.out.println("Failed test report: " + failures.size() + " failing test cases from " + reports + " XML reports");
    }

    private static boolean isTestReport(Path path) {
        Path parent = path.getParent();
        return parent != null && parent.getParent() != null
                && "target".equals(parent.getParent().getFileName().toString())
                && ("surefire-reports".equals(parent.getFileName().toString())
                || "failsafe-reports".equals(parent.getFileName().toString()))
                && path.getFileName().toString().startsWith("TEST-")
                && path.getFileName().toString().endsWith(".xml")
                && Files.isRegularFile(path);
    }

    private static String format(String relative, Element test, Element result) {
        return "=== " + test.getAttribute("classname") + "." + test.getAttribute("name") + " ===\n"
                + "Source: " + relative + "\n"
                + "Time: " + test.getAttribute("time") + " s\n"
                + "Result: " + result.getTagName() + "\n"
                + "Exception: " + result.getAttribute("type") + "\n"
                + "Message: " + result.getAttribute("message") + "\n"
                + result.getTextContent();
    }

    private static String redact(String text) {
        String result = AUTHORIZATION.matcher(text).replaceAll("$1[REDACTED]");
        result = SECRET.matcher(result).replaceAll("$1[REDACTED]");
        result = URL_CREDENTIALS.matcher(result).replaceAll("$1[REDACTED]@");
        return GITHUB_TOKEN.matcher(result).replaceAll("[REDACTED]");
    }
}
