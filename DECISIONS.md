## ADR-001 | 2026-12-29 | Manage powervoice-rearm through Z-Platform

Run the scheduled recovery test with fake ADB. Preserve the existing Mac
runner and keep phone installation as an explicit device operation.

Keep app.toml as the primary declaration. Run just test for the local
checks and zp doctor powervoice-rearm before delivery. Clean preserves
generated platform files in a dated backup.
