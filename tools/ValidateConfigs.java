import java.io.File;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * Parses each YAML file given on the command line and reports any that fail.
 *
 * Run as a single-file source program (JDK 11+), with the project's own
 * dependencies on the classpath:
 *
 *   java -cp "target/lib/*" tools/ValidateConfigs.java config/*.yml
 *
 * Why this exists: OIIntegrator is driven almost entirely by YAML, and a
 * malformed config file is the most common way to break it -- the
 * troubleshooting guide lists indentation errors and mismatched colons as the
 * usual startup failure. A syntax error is only discovered at launch, which for
 * a customer means a connector that will not start.
 *
 * It deliberately uses the same Jackson YAMLFactory the application uses
 * (see ConfigUtils.loadAndParseYaml), rather than a generic YAML linter, so a
 * pass here means the same parser that runs in production accepts the file.
 *
 * This is a syntax check, not a schema check: it does not verify that required
 * keys are present or that a consumer block is coherent. Those are validated at
 * runtime by ConsumerConfig/MasterConfig.
 */
public class ValidateConfigs {

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("usage: ValidateConfigs <file.yml> [file.yml ...]");
            System.exit(2);
        }

        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        List<String> failures = new ArrayList<String>();
        int checked = 0;

        for (String path : args) {
            File f = new File(path);
            if (!f.isFile()) {
                // A glob that matched nothing expands to the literal pattern.
                System.out.println("  SKIP  " + path + " (not a file)");
                continue;
            }

            ++checked;
            try {
                JsonNode root = mapper.readTree(f);
                // A comment-only or empty document parses to MissingNode, not
                // NullNode, so both have to be checked. Such a file yields no
                // config at all at runtime rather than an error, which is worth
                // surfacing.
                if (root == null || root.isNull() || root.isMissingNode()) {
                    System.out.println("  WARN  " + path + " (parsed to nothing; empty or comments only)");
                } else {
                    System.out.println("  ok    " + path);
                }
            } catch (Exception ex) {
                // getOriginalMessage() omits the source snippet, keeping CI output
                // readable; the location is reported separately by Jackson.
                String msg = ex.getMessage();
                if (msg != null) {
                    msg = msg.replace('\n', ' ');
                    if (msg.length() > 400) {
                        msg = msg.substring(0, 400) + "...";
                    }
                }
                System.out.println("  FAIL  " + path);
                System.out.println("        " + msg);
                failures.add(path);
            }
        }

        System.out.println();
        System.out.println(checked + " file(s) checked, " + failures.size() + " invalid");

        if (!failures.isEmpty()) {
            for (String f : failures) {
                System.out.println("::error file=" + f + "::YAML parse error in " + f);
            }
            System.exit(1);
        }
    }
}
