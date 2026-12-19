// Splits each letter from its accents (é → e + ´) and drops the accents.
function transform(text) {
  return text.normalize("NFD").replace(/\p{M}+/gu, "");
}
