// Every letter in capitals, using the phone's language rules (Turkish i → İ).
function transform(text, ctx) {
  return text.toLocaleUpperCase(ctx.locale);
}
