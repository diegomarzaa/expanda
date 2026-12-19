// "Hola mundo!" → "Hola%20mundo%21": safe to paste into a link.
function transform(text) {
  return encodeURIComponent(text).replace(/[!'()*~]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase());
}
