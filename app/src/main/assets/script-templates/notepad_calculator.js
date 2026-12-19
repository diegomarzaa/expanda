// A notepad calculator with variables, line by line:
//   price = 12.5                 defines a variable
//   total = price * 3 * 1.21     defines one from others and shows "→ 45.375"
//   round(total) =               a line ending in "=" gets its result
// You can use + - * / % ^, parentheses and any Math function: sqrt, round, min, max, PI…
// Run it again after editing: old "→" results are recalculated.
function transform(text) {
  const vars = {};
  return text.split("\n").map((line) => {
    const clean = line.replace(/\s*→.*$/, "");
    try {
      const definition = /^\s*([A-Za-z_]\w*)\s*=\s*(.+?)\s*$/.exec(clean);
      if (definition) {
        const value = evaluate(definition[2], vars);
        vars[definition[1]] = value;
        const isPlainNumber = /^-?\d+(\.\d+)?$/.test(definition[2].trim());
        return isPlainNumber ? clean : clean + " → " + show(value);
      }
      const question = /^(.+?)\s*=\s*(-?[\d.]+)?\s*$/.exec(clean);
      if (question) return question[1] + " = " + show(evaluate(question[1], vars));
    } catch (error) {
      return clean + " → ⚠ " + error.message;
    }
    return line;
  }).join("\n");
}

function evaluate(expression, vars) {
  if (!/^[\w\s.+\-*/%^(),]*$/.test(expression)) throw new Error("unexpected character");
  const names = Object.keys(vars);
  const code = expression
    .replace(/\^/g, "**")
    .replace(/[A-Za-z_]\w*/g, (name) => {
      if (name in vars) return name;
      if (typeof Math[name] === "function" || typeof Math[name] === "number") return "Math." + name;
      if (Math[name.toUpperCase()] !== undefined) return "Math." + name.toUpperCase();
      throw new Error("unknown " + name);
    });
  const value = new Function(...names, "return (" + code + ");")(...names.map((n) => vars[n]));
  if (typeof value !== "number" || !isFinite(value)) throw new Error("not a number");
  return value;
}

function show(value) {
  return String(Number(value.toPrecision(10)));
}
