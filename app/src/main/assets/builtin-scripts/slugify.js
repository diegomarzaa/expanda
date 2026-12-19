// "¡Hola, Mundo!" → "hola-mundo": no accents, lower case, dashes between words.
function transform(text) {
  return text
    .normalize("NFD").replace(/\p{M}+/gu, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}
