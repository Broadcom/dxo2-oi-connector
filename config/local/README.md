# config/local

Scratch space for your own local configuration overrides, e.g. a personal copy
of a connector config you're editing while debugging, or a config pointed at a
local/lab endpoint instead of a real customer tenant.

Nothing you put in this directory is ever committed: `config/local/.gitignore`
ignores everything here except this README, so it's safe to drop real or
half-finished config files without risk of accidentally checking one in.

This is not where sample/template configs live (see `config/samples/`), and
it's not a replacement for `resources/`, which is where the app's real
per-customer configs are read from today.
