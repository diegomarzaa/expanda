// Keeps the first copy of every line and drops repeats.
function transform(text) {
  return [...new Set(text.split("\n"))].join("\n");
}
