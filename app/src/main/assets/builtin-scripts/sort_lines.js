// Sorts the lines alphabetically, ignoring capitals.
function transform(text) {
  return text
    .split("\n")
    .sort((a, b) => a.toLowerCase() < b.toLowerCase() ? -1 : a.toLowerCase() > b.toLowerCase() ? 1 : 0)
    .join("\n");
}
