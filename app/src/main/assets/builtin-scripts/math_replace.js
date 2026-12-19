// Finds the arithmetic at the end of the text before the cursor and replaces it with the result.
// Supports + - * / % ^ and parentheses: "2+3*4" → 14, "(1+2)^2" → 9.
function transform(text) {
  const match = /[-+]?\s*(?:\d+(?:\.\d+)?|\([^\n]+\))(?:\s*[-+*/%^]\s*(?:\d+(?:\.\d+)?|\([^\n]+\)))+\s*$/.exec(text);
  if (!match) return text;
  const value = evaluate(match[0].trim());
  if (!isFinite(value)) throw new Error("Result is not a number");
  const result = String(Number(value.toPrecision(12)));
  const leading = match[0].match(/^\s*/)[0];
  return text.slice(0, match.index) + leading + result;
}

// A tiny recursive-descent parser: each function handles one level of precedence.
function evaluate(source) {
  let i = 0;
  const peek = () => { while (source[i] === " ") i++; return source[i]; };
  const take = (c) => peek() === c && ++i;
  const sum = () => {
    let v = product();
    for (;;) {
      if (take("+")) v += product();
      else if (take("-")) v -= product();
      else return v;
    }
  };
  const product = () => {
    let v = power();
    for (;;) {
      if (take("*")) v *= power();
      else if (take("/")) v /= power();
      else if (take("%")) v %= power();
      else return v;
    }
  };
  const power = () => {
    const base = unary();
    return take("^") ? Math.pow(base, power()) : base;
  };
  const unary = () => take("-") ? -unary() : take("+") ? unary() : atom();
  const atom = () => {
    if (take("(")) {
      const v = sum();
      if (!take(")")) throw new Error("Missing )");
      return v;
    }
    const number = /^\d+(\.\d+)?/.exec(source.slice(i, i + 64).replace(/^ +/, ""));
    if (!number) throw new Error("Unexpected '" + (peek() || "end") + "'");
    peek();
    i += number[0].length;
    return Number(number[0]);
  };
  const value = sum();
  if (peek() !== undefined) throw new Error("Unexpected '" + peek() + "'");
  return value;
}
