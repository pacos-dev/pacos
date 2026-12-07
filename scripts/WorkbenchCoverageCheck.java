import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Enforces the same Workbench coverage policy in Jenkins and GitHub Actions. */
public class WorkbenchCoverageCheck {
    private static final double MINIMUM = 80.0;
    private static final List<Module> MODULES = List.of(
            new Module("pacos-base", "org/pacos/base/component/workbench"),
            new Module("pacos-common", "org/pacos/common/view/workbench"),
            new Module("pacos-core", "org/pacos/core/component/workbench"));

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length == 0 ? "." : args[0]);
        List<String> rows = new ArrayList<>(List.of("| Module | Line coverage | Branch coverage |", "|---|---:|---:|"));
        boolean failed = false;
        for (Module module : MODULES) {
            try {
                Coverage coverage = read(root, module);
                double lines = coverage.lines().percentage();
                rows.add("| " + module.name() + " | " + format(coverage.lines()) + " | " + format(coverage.branches()) + " |");
                failed |= !Double.isFinite(lines) || lines < MINIMUM;
            } catch (Exception exception) {
                System.err.println(module.name() + ": " + exception.getMessage());
                rows.add("| " + module.name() + " | unavailable | unavailable |");
                failed = true;
            }
        }
        String summary = String.join("\n", rows) + "\n\nMinimum line coverage per Workbench module: 80%.\n";
        System.out.print(summary);
        Path output = root.resolve("target/workbench-coverage-summary.md");
        Files.createDirectories(output.getParent());
        Files.writeString(output, summary);
        if (failed) {
            System.exit(1);
        }
    }

    private static Coverage read(Path root, Module module) throws Exception {
        Path report = root.resolve("modules").resolve(module.name()).resolve("target/site/jacoco/jacoco.xml");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        var document = factory.newDocumentBuilder().parse(report.toFile());
        var packages = document.getElementsByTagName("package");
        Counts lines = new Counts(0, 0);
        Counts branches = new Counts(0, 0);
        for (int index = 0; index < packages.getLength(); index++) {
            Element pkg = (Element) packages.item(index);
            String name = pkg.getAttribute("name");
            if (name.equals(module.packageName()) || name.startsWith(module.packageName() + "/")) {
                lines = lines.plus(counter(pkg, "LINE"));
                branches = branches.plus(counter(pkg, "BRANCH"));
            }
        }
        return new Coverage(lines, branches);
    }

    private static Counts counter(Element parent, String type) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && element.getTagName().equals("counter")
                    && element.getAttribute("type").equals(type)) {
                return new Counts(Long.parseLong(element.getAttribute("covered")), Long.parseLong(element.getAttribute("missed")));
            }
        }
        return new Counts(0, 0);
    }

    private static String format(Counts counts) {
        return Double.isFinite(counts.percentage()) ? String.format(Locale.ROOT, "%.2f%%", counts.percentage()) : "n/a";
    }

    private record Module(String name, String packageName) {}
    private record Coverage(Counts lines, Counts branches) {}
    private record Counts(long covered, long missed) {
        Counts plus(Counts other) {
            return new Counts(covered + other.covered, missed + other.missed);
        }
        double percentage() {
            return covered + missed == 0 ? Double.NaN : 100.0 * covered / (covered + missed);
        }
    }
}
