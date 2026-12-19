// Every letter in lower case, using the phone's language rules.
function transform(text, ctx) {
  return text.toLocaleLowerCase(ctx.locale);
}
