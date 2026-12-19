// JSON → an indented "key: value" outline that is easy to read on a phone.
// Lists of simple values are joined with commas; lists of objects become numbered items.
function transform(text) {
  return render(JSON.parse(text), 0).join("\n");
}

function render(value, depth) {
  const pad = "  ".repeat(depth);
  if (Array.isArray(value)) {
    if (value.every((item) => item === null || typeof item !== "object")) return [pad + value.join(", ")];
    return value.flatMap((item, i) => [pad + (i + 1) + ".", ...render(item, depth + 1)]);
  }
  if (value !== null && typeof value === "object") {
    return Object.entries(value).flatMap(([key, item]) => {
      const simple = item === null || typeof item !== "object" ||
        (Array.isArray(item) && item.every((x) => x === null || typeof x !== "object"));
      if (simple) return [pad + key + ": " + (Array.isArray(item) ? item.join(", ") : String(item))];
      return [pad + key + ":", ...render(item, depth + 1)];
    });
  }
  return [pad + String(value)];
}
