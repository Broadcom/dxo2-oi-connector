# Third-Party Notices

This project bundles the following open-source libraries in its runtime
distribution (`target/lib/`). Each is used unmodified and remains under its
own license. Full license texts are available from the project links or in the
respective jar's `META-INF/`.

| Library | Version | License |
|---|---|---|
| jackson-core, jackson-annotations, jackson-databind | 2.15.3 | Apache-2.0 |
| jackson-dataformat-yaml | 2.15.3 | Apache-2.0 |
| snakeyaml | 2.1 | Apache-2.0 |
| json-path | 2.4.0 | Apache-2.0 |
| json-smart, accessors-smart | 2.3 / 1.2 | Apache-2.0 |
| asm | 5.0.4 | BSD-3-Clause |
| log4j-api, log4j-core | 2.24.0 | Apache-2.0 |
| log4j-slf4j-impl | 2.17.1 | Apache-2.0 |
| slf4j-api | 1.7.36 | MIT |
| commons-httpclient | 3.1 | Apache-2.0 |
| commons-codec | 1.2 | Apache-2.0 |
| commons-logging | 1.0.4 | Apache-2.0 |
| jdom2 | 2.0.5 / 2.0.6.1 | JDOM license (Apache-style) |
| kafka-clients | 3.3.1 | Apache-2.0 |
| commons-cli, commons-lang | 1.2 / 2.4 | Apache-2.0 |
| reload4j, slf4j-reload4j | 1.2.25 / 1.7.36 | Apache-2.0 / MIT |
| snmp4j | 2.2.4 | Apache-2.0 (`vendor-repo/`) |
| org.eclipse.emf.common, .ecore, .ecore.xmi, .ecore.change, org.eclipse.xsd | 2.2.x (2007) | EPL-1.0 (`vendor-repo/`, provided scope) |
| tuscany-sdo-* | 1.1.1 | Apache-2.0 (provided scope) |

Full texts: [`licenses/Apache-2.0.txt`](licenses/Apache-2.0.txt),
[`licenses/EPL-1.0.txt`](licenses/EPL-1.0.txt); see also [`NOTICE`](NOTICE).

No GPL/LGPL/AGPL or proprietary third-party code is included in the
repository (the `oncrpc`/ACPLT jar, which is LGPL, and the CA SOI/Oracle jars
are supplied separately; see `vendor-repo/README.md`).

Maintainers: regenerate this list after any dependency change with
`mvn dependency:list -DincludeScope=runtime` and verify each license.
Note `commons-httpclient` 3.1 is end-of-life upstream; it is retained to avoid
behavior changes.
