# Sample Declarative Plugin Pack (`community.team-standup-pack`)

Zero-code Obsidian-style pack distributed as a `.zip` archive. Expanda validates every path and file extension before installing, rejecting `.dex`, `.jar`, `.apk`, `.so`, and path traversal entries.

## Structure
- `expanda-plugin.json` — plugin ID, display metadata, capabilities, `variables` map, and `commands` for the Command Palette (`,,`).
- `snippets.yml` — standard Espanso YAML (plus optional `x_expanda:` tags/scopes).

## Packaging & Installing
```bash
cd examples/sample-plugin-pack
zip -r ../../standup-plugin-pack.zip expanda-plugin.json snippets.yml
```
Then open **Expanda → Plugins → Install .zip pack**, select `standup-plugin-pack.zip`, and import or sync its snippet matches.
