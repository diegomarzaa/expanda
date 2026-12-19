// A capital at the start and after . ! ? or a new line; everything else in lower case.
function transform(text, ctx) {
  let capitalize = true;
  let out = "";
  for (const ch of text) {
    if (/\p{L}/u.test(ch)) {
      out += capitalize ? ch.toLocaleUpperCase(ctx.locale) : ch.toLocaleLowerCase(ctx.locale);
      capitalize = false;
    } else {
      out += ch;
      if (".!?\n".includes(ch)) capitalize = true;
    }
  }
  return out;
}
