# Third-Party Notices

This project depends on the following open-source libraries. Each is used
unmodified and remains under its own license. Full license texts are available
from the project links or in the respective jar's `META-INF/`.

| Library | Version | License |
|---|---|---|
| jackson-core, jackson-annotations, jackson-databind | 2.15.3 | Apache-2.0 |
| jackson-dataformat-yaml | 2.15.3 | Apache-2.0 |
| snakeyaml (transitive) | 2.1 | Apache-2.0 |
| json-path | 2.4.0 | Apache-2.0 |
| json-smart, accessors-smart (transitive) | 2.3 / 1.2 | Apache-2.0 |
| asm (transitive) | 5.0.4 | BSD-3-Clause |
| log4j-api, log4j-core | 2.24.0 | Apache-2.0 |
| log4j-slf4j-impl | 2.17.1 | Apache-2.0 |
| slf4j-api | 1.7.36 | MIT |
| commons-httpclient | 3.1 | Apache-2.0 |
| commons-codec, commons-logging (transitive) | see `mvn dependency:tree` | Apache-2.0 |
| jdom2 | 2.0.6.1 | JDOM license (Apache-style) |

Full text of the Apache License 2.0: [`licenses/Apache-2.0.txt`](licenses/Apache-2.0.txt).
See also [`NOTICE`](NOTICE).

No Eclipse Public License (EPL) components are used by this branch; the EPL
components (Eclipse EMF/XSD) belong to the `connacel-2` branch only.

Maintainers: regenerate this list after any dependency change with
`mvn dependency:list -DincludeScope=runtime` and verify each license.
Note `commons-httpclient` 3.1 is end-of-life upstream.
