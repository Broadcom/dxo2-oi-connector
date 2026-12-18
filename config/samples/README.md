# config/samples

Home for generic, shareable example/template configuration files, i.e. configs
with no customer data, credentials, or deployment-specific details.

This is deliberately separate from `resources/`, which currently mixes three
different kinds of file together: live per-customer configs (several with
unredacted credentials, flagged for urgent rotation), one generic template
(`connaccel-config-base.xml`), and deployment/dev-scratch files unrelated to
configuration at all (see
issue #2).

Nothing has been moved here yet. Migrating the existing safe template
(`resources/connaccel-config-base.xml`) into this directory is a deliberate
follow-up, not done automatically, since `pom.xml`'s assembly descriptor
(`src/assembly/deploy.xml`) and `tools/smoke-test.sh` currently reference it at
its existing path — moving it means updating those too, and is worth doing as
its own reviewed change rather than a silent side effect.
