// CSV → aligned Markdown table.
// Works with commas, semicolons or tabs (it picks the one the first row uses most).
// The first row is the header; quoted cells may contain separators ("Smith, John").
// Number columns are right-aligned.
function transform(text) {
  const lines = text.trim().split(/\r?\n/).filter((line) => line.trim() !== "");
  if (lines.length === 0) return text;
  const separator = [",", ";", "\t"]
    .sort((a, b) => lines[0].split(b).length - lines[0].split(a).length)[0];
  const rows = lines.map((line) => parseRow(line, separator));
  const columns = Math.max(...rows.map((row) => row.length));
  rows.forEach((row) => { while (row.length < columns) row.push(""); });

  const widths = [...Array(columns)].map((_, c) => Math.max(3, ...rows.map((row) => row[c].length)));
  const numeric = widths.map((_, c) =>
    rows.length > 1 && rows.slice(1).every((row) => row[c] === "" || /^-?[\d.,]+%?$/.test(row[c])));

  const format = (row) => "| " + row
    .map((cell, c) => numeric[c] ? cell.padStart(widths[c]) : cell.padEnd(widths[c]))
    .join(" | ") + " |";
  const rule = "| " + widths
    .map((width, c) => numeric[c] ? "-".repeat(width - 1) + ":" : "-".repeat(width))
    .join(" | ") + " |";
  return [format(rows[0]), rule, ...rows.slice(1).map(format)].join("\n");
}

// Splits one line, honouring "quoted, cells" and "" escapes.
function parseRow(line, separator) {
  const cells = [];
  let cell = "", quoted = false;
  for (let i = 0; i < line.length; i++) {
    const ch = line[i];
    if (quoted) {
      if (ch === '"' && line[i + 1] === '"') { cell += '"'; i++; }
      else if (ch === '"') quoted = false;
      else cell += ch;
    } else if (ch === '"') quoted = true;
    else if (ch === separator) { cells.push(cell.trim()); cell = ""; }
    else cell += ch;
  }
  cells.push(cell.trim());
  return cells;
}
