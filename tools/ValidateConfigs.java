import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;

/**
 * Parses each XML config file given on the command line and reports any that fail.
 *
 * Run as a single-file source program (JDK 11+), with the project's own
 * dependencies on the classpath:
 *
 *   java -cp "target/lib/*" tools/ValidateConfigs.java resources/connaccel-config*.xml
 *
 * Why this exists: ConnAccel is driven by XML config under resources/
 * (root element <ConnAccel>), and a malformed config is only discovered at
 * launch -- ConnectorAccelerator.initialize() logs "is not well-formed XML"
 * and fails to start.
 *
 * It deliberately uses the same parser ConnectorAccelerator itself uses (plain
 * `new SAXBuilder().build(file)`, see ConnectorAccelerator.java), rather than a
 * generic XML linter, so a pass here means the same parser that runs in
 * production accepts the file.
 *
 * This is a well-formedness check, not a schema check: it does not verify that
 * required elements/attributes are present or that a Connector block is
 * coherent -- there is no DTD/XSD for this format, and ConnectorConfig itself
 * only validates structure at runtime.
 */
public class ValidateConfigs {

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("usage: ValidateConfigs <file.xml> [file.xml ...]");
            System.exit(2);
        }

        SAXBuilder builder = new SAXBuilder();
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
                Document doc = builder.build(f);
                String rootName = doc.getRootElement().getName();
                if (!"ConnAccel".equals(rootName)) {
                    System.out.println("  WARN  " + path + " (well-formed, but root element is <" + rootName + ">, not <ConnAccel>)");
                } else {
                    System.out.println("  ok    " + path);
                }
            } catch (JDOMException ex) {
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
            } catch (Exception ex) {
                System.out.println("  FAIL  " + path);
                System.out.println("        " + ex);
                failures.add(path);
            }
        }

        System.out.println();
        System.out.println(checked + " file(s) checked, " + failures.size() + " invalid");

        if (!failures.isEmpty()) {
            for (String f : failures) {
                System.out.println("::error file=" + f + "::XML parse error in " + f);
            }
            System.exit(1);
        }
    }
}
