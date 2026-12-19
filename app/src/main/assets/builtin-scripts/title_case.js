// A capital at the start of every word. "don't" stays one word; "3rd" keeps its lower case.
function transform(text, ctx) {
  const chars = [...text];
  const isLetter = (c) => c !== undefined && /\p{L}/u.test(c);
  let boundary = true;
  let out = "";
  chars.forEach((ch, i) => {
    if (isLetter(ch)) {
      out += boundary ? ch.toLocaleUpperCase(ctx.locale) : ch.toLocaleLowerCase(ctx.locale);
      boundary = false;
    } else {
      out += ch;
      const apostrophe = (ch === "'" || ch === "’") && isLetter(chars[i - 1]) && isLetter(chars[i + 1]);
      boundary = !/\d/.test(ch) && !apostrophe;
    }
  });
  return out;
}
