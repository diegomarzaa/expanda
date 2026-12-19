// "Hola%20mundo" → "Hola mundo". A broken % sequence throws and leaves the text alone.
function transform(text) {
  return decodeURIComponent(text);
}
