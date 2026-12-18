# vendor-repo

File-based Maven repository for jars with no public coordinate. It currently
holds the EMF/XSD OSGi bundles (EPL-1.0) and `snmp4j` 2.2.4 (Apache-2.0).

## Not included (must be supplied by the maintainer)

These were removed for licensing reasons. The project will **not compile**
until the code that needs them is provided with its own licensed copies:

| Artifact | Needed by | Where to get it |
|---|---|---|
| CA SOI/UCF SDK: `core-api`, `core-impl`, `catalyst-usm`, `ca-sam-connector-framework`, `ssa2ucf` | `ConnectorAccelerator`, `ConnectorInstance`, `BaseMdrProcessor` | Proprietary; from the CA SOI/USM product install (`.../SOI/lib/`) under your own license |
| `kafkaconsumer` (`com.broadcom.aiops`) | `BaseMdrProcessor` Kafka processor | Internal project; obtain from its owner |
| `ojdbc6` 11.1.0.7.0 | JDBC polling (Oracle) | Oracle download, under Oracle's license terms |
| `oncrpc` with `org.acplt.oncrpc.apps.jportmap` (ACPLT/J, LGPL) | `EIFListener` | ACPLT/J source/binary build that includes `jportmap`; the public `org.acplt:oncrpc:1.0.7` lacks it |

To install a jar locally:

    mvn install:install-file -Dfile=<jar> -DgroupId=<g> -DartifactId=<a> -Dversion=<v> -Dpackaging=jar

then re-add the matching `<dependency>` to `pom.xml` (coordinates are in git
history: `git show 3fb42f4:pom.xml`).
