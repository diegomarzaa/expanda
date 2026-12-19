// Replaces the text with how many words and characters it has.
function transform(text) {
  const trimmed = text.trim();
  const words = trimmed ? trimmed.split(/\s+/).length : 0;
  return words + " words, " + text.length + " chars";
}
